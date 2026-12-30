# Technical Memo — AVAI: Processes that change several services

Related iteration: [Availability](../../Availability.md). Driver: QAS6. Requirements: P2-FR1, P2-FR2 and P2-FR3.

## Issue

Each new feature changes three services. With one database for each service, a single transaction is no longer possible.

## Problem

How can one request change several services, and leave all of them consistent when a step fails?

## Summary of solution

Each process is a saga. The C of the service that receives the request is the orchestrator: it saves the state, sends commands, receives replies, and undoes the steps when one fails.

## Adopt the following tactics

- **Rollback:** each step has an undo.
- **Retry:** a message is sent again until it is confirmed.

## Factors

- Class guidance asks for an orchestrator.
- RabbitMQ can deliver a message twice, or late.
- A service can restart in the middle.

## Solution

**AVAI-04** — rules for the three processes:

1. The state and the commands are saved in one transaction, so the process continues after a restart.
2. A repeated command has no second effect.
3. The step that can refuse comes first.
4. If a step fails or the time limit passes, the others are undone.

| | P2-FR1 — Consolidate A into B | P2-FR2 — Close a membership | P2-FR3 — Lost copy |
|---|---|---|---|
| Orchestrator | GenresC | ReadersC | LendingC |
| Start | Close A to new uses | Reader is `CLOSING` | Close the loan, block new loans |
| Commands | `ReclassifyBooks`, `ReplaceInterests` | `BlockReader`, then `DisableAccount` | Today, one event for Books and Readers |
| End | Delete A | Reader is `CLOSED` | Loan closed as lost |
| Undo | Return only what was moved and nobody changed later | Unblock, enable the account | Open the loan again |

**Important detail of P2-FR2:** Lending counts the active loans and blocks the reader in the same step. If it were two steps, a loan could be created between them. The block already exists, from P2-FR3.

## Motivation and trade-offs

One place knows the state and the rule, and no new service is needed. The cost is that users can see intermediate states, and each process needs its own failure tests.

## Alternatives

- **One transaction across the services:** blocks all of them.
- **Saga without an orchestrator (choreography):** the current style of P2-FR3, and the choice of `microservices/ADD`. The state is harder to follow, and class guidance asks for an orchestrator.
- **Orchestrator in a new service:** clearer, but at least two more processes.
- **Orchestrator in the service that receives the request (selected).**

## Pending issues

- **P2-FR2:** a token is valid for 10 hours, so a disabled user can use it until it expires. New loans are refused immediately.
- **P2-FR3:** Lending already saves the state and undoes the process, but uses events and not commands. Also, the LMS has no number of copies for each book, so a new loan of the same ISBN is not refused.

## Verification

E5, for each process: success, refusal, no answer, repeated command, restart of the orchestrator, and two requests at the same time.

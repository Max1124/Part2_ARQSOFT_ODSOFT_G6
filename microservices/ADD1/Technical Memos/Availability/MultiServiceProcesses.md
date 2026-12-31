# Technical Memo — AVAI: Processes that change several services

Related iteration: [Availability](../../Availability.md). Driver: QAS6. Requirements: P2-FR1, P2-FR2 and P2-FR3. Faculty basis: ARQSOFT Project 2, section 1.3.2.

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

1. The state is saved before the command is sent. The command is repeated until there is a reply, so the process continues after a restart or a lost message.
2. A repeated command has no second effect.
3. The step that can refuse comes first.
4. If a step fails or the time limit passes, the others are undone.

| | P2-FR1 — Consolidate A into B | P2-FR2 — Close a membership | P2-FR3 — Lost copy |
|---|---|---|---|
| Orchestrator | GenresC | ReadersC | LendingC |
| Start | Close A to new uses | Reader is `CLOSING` | Close the loan, block new loans |
| Commands | `ChangeBooksGenre`, `ChangeReadersInterest` | `BlockReader`, then `DisableAccount` | Today, one event for Books and Readers |
| End | Delete A, when the copies in Genres show that nothing uses it | Reader is `CLOSED` | Loan closed as lost |
| Undo | Return only what was moved and nobody changed later | Unblock, enable the account | Open the loan again |

**P2-FR1 is implemented.** The rules above are in the package `processes`, which any process can use. `genreconsolidation` has only the rules of the genres. During the process, A cannot be chosen, renamed or deleted, and B cannot be renamed or deleted.

**Important detail of P2-FR2:** Lending counts the active loans and blocks the reader in the same step. If it were two steps, a loan could be created between them. The block already exists, from P2-FR3.

**AVAI-05** — a lost copy cannot be lent. Today BooksC saves the lost copy, but the LMS does not know how many copies a book has, so it still accepts a new loan of the same ISBN.

1. Books has a new number: the total copies of each book. The librarian gives it, and it goes to Lending in the event of the book, as an optional field.
2. The available copies are the total minus the lost ones. BooksC already saves each lost copy, and removes the mark if the process is undone.
3. LendingC also saves each loss that it reports. It refuses a new loan when the active loans are equal to the total minus the losses.
4. This check is inside the write lock of LendingC, with its own data. The copy is unavailable immediately, without waiting for an event.

## Motivation and trade-offs

One place knows the state and the rule, and no new service is needed. The cost is that users can see intermediate states, and each process needs its own failure tests.

## Alternatives

- **One transaction across the services:** blocks all of them.
- **Saga without an orchestrator (choreography):** the current style of P2-FR3, and the choice of `microservices/ADD`. The state is harder to follow, and class guidance asks for an orchestrator.
- **Orchestrator in a new service:** clearer, but at least two more processes.
- **Orchestrator in the service that receives the request (selected).**

## Pending issues

- **P2-FR2:** a token is valid for 10 hours, so a disabled user can use it until it expires. New loans are refused immediately.
- **P2-FR3:** Lending already saves the state and undoes the process, but uses events and not commands. AVAI-05 is missing.
- **Books that already exist** have no number of copies. The PO must say which value they receive, because one copy would refuse loans that are accepted today.

## Verification

*P2-FR1 was tested with the 12 real processes and RabbitMQ (`verify.ps1`): success, refusals, ReadersC stopped, GenresC restarted in the middle, and a repeated request. In 12 runs with books registered at the same moment, no book was lost. A genre with 400 books took 9 seconds. The other processes are planned.*

E5, for each process: success, refusal, no answer, repeated command, restart of the orchestrator, and two requests at the same time.

# Technical Memo — AVAI: P2-FR3 Report a lost copy (as-is, to-be and evidence)

Related iteration: [Availability](../../Availability.md). Uses the orchestrator described in [Processes that change several services](MultiServiceProcesses.md). Driver: QAS6. Requirement: P2-FR3 (Student C). Code: `src/main/java/pt/psoft/g1/psoftg1/lostcopy`.

## Issue

A librarian reports a lost copy of a lent book. The loan, the copy and the reader's standing live in three services, each with its own database.

## Problem

How can one request close the loan with a loss outcome, mark the copy lost, and block the reader, and leave all three consistent if a step or the broker fails?

## Summary of solution

`LostCopyReport` in LendingC defines the process and `ProcessEngine` (the team's orchestrator) runs it. BooksC marks the copy lost, then ReadersC blocks the reader. Only when both did it, LendingC closes the loan as lost. If a step refuses or does not answer, the steps already done are undone and the librarian gets `409`.

## As-is

![As-is](../../Images/Avai-LostCopy-AsIs.png)

The Project 1 monolith has no lost-copy request. A lost book would be returned with a comment, so a fine can be created, the copy is not marked and the reader is not blocked. One database transaction made this simple, and it is no longer possible with one database for each service.

## To-be

![To-be success](../../Images/Avai-LostCopy-Success.png)

![To-be failure](../../Images/Avai-LostCopy-Compensation.png)

![State](../../Images/Avai-LostCopy-State.png)

## Adopt the following tactics

- **Rollback:** each step has an undo; `ProcessEngine` runs them in reverse order.
- **Retry:** commands are resent until answered; the number of retries and the time limit come from the engine configuration.
- **Removal of the shared transaction:** each step is local to its service.

## Patterns

| Pattern | In P2-FR3 |
|---|---|
| Saga (orchestrated) | `LostCopyReport` says which services take part and the rules; `ProcessEngine` runs the steps and the undo |
| Message broker | RabbitMQ, queues `lms.<service>.commands.v1` and `lms.<service>.replies.v1` |
| Outbox | The process state is saved before the commands are published; `continueAll` publishes again after a failure or a restart |
| Domain events | The loan closed as lost is published by the normal event journal, in the past tense |
| Database per service | `LendingLoss` and `ReaderLendingBlock` in Lending, `LostCopy` in Books, `ReaderBlock` in Readers. No service reads another one's tables |
| CQRS | The request is a command to LendingC (`@CommandSide`). `GET .../loss` shows the process state |

## Factors

- RabbitMQ can deliver a message twice, or late.
- A service can restart in the middle.
- The loan must not be closed if the copy or the reader could not be handled.

## Solution

**LOSS-01** — A new process for each request, with its own `processId`. An undone report does not block a later retry of the same loan.

**LOSS-02** — The rules are checked before anything changes: the loan exists (`404`), is active and is not already reported (`409`), and the `If-Match` version is current. Books goes first because it can refuse (book not found) and it is the cheapest to undo.

**LOSS-03** — Steps are saved once for each `processId`. A repeated command has no second effect (`StepRecord`).

**LOSS-04** — While the process runs, `LostCopyGuard` refuses to return or renew the loan (`409`) and to start new loans of the reader (`403`), inside the service lock.

**LOSS-05** — The loan is closed as lost (`markLost`, commentary `LOST: ...`, no fine) in the last local step (`finish`). If the engine cannot finish it, the step is retried and the loan stays open.

**LOSS-06** — The answer is `200` when completed, `409` when undone, and `202` when still running after `lms.saga.wait-ms`.

**LOSS-07** — After completion, new loans of the reader are still refused (`ReaderLendingBlock`).

## Motivation and trade-offs

No new service and no transaction across databases. The process state is saved, so it continues after a restart. A single orchestrator is easier to follow than choreography and is reused by P2-FR1. The cost is intermediate states that a client may see (`202`), and that LendingC must be running to finish a process.

## Alternatives

- **One transaction across the services:** blocks all of them.
- **Orchestrator in a new service:** clearer, but needs another service.
- **Choreography with events (the first version of this feature, pushed as `70d53ce`):** state is hard to follow and the outbox and relayer were duplicated. Replaced by the team's `ProcessEngine`.
- **Closing the loan with the normal return:** reuses code, but creates a fine and loses the loss outcome. Rejected.

## Evidence

| What | Where |
|---|---|
| Consumer-driven contract of the two commands (consumer examples, provider fields) | `LostCopyContractTest`, `src/test/resources/contracts/lostcopy` |
| Rules, order of steps, finish, repeat safety, reader block, guard | `LostCopyReportTest` |
| Books and Readers steps: apply, refuse, undo | `LostCopyStepsTest` |
| HTTP answers (200, 202, 409, 400, 404) | `LostCopyControllerTest` |
| Engine: retry, timeout, undo, restart | `ProcessEngineIT`, `ProcessCommandsReceiverIT` (team) |
| Loan closing and reopening | `LendingTest` |

The process was also run through the gateway with the 12 real processes and RabbitMQ, without failures ([evidence](../../Evidence/Failures/README.md)). Not run yet: a participant or the broker stopped during this process (E5).

## Pending issues

- **Copy count (AVAI-05).** The LMS has no number of copies. The process records the lost copy for the ISBN and the loan. It does not yet make the copy unavailable for lending. This needs the new optional field in Books and its event, and the check in LendingC.
- A lost loan counts as returned in the existing statistics and has no fine.
- There is no endpoint to unblock a reader or to confirm that a lost copy was found.
- The event store, the snapshot replay and the second type of database from the group guidance are not part of this feature.

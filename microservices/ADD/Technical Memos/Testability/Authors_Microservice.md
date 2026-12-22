# Technical Memo — TST-AUT: Authors microservice testability

Related document: [Testability](../../Testability.md). Drivers: QAS9, QAS10, QAS11 and QAS12. Related requirements: AUT-FR1 to AUT-FR8, X-FR1 and X-FR2 in [ADD.md](../../ADD.md). This memo builds on the [Extensibility memo](../Extensibility/Authors_Microservice.md) and the [Configurability memo](../Configurability/Authors_Microservice.md).

## Issue

Authors will exchange events with other services and will use two databases and a broker. If every test needs all of these running, the tests will be slow and it will be hard to find the cause of a failure.

## Problem

How can we test Authors alone and still prove that it works correctly with the broker and the other services?

## Summary of solution

Authors will be tested at different levels. Most tests will run without a broker or other services. Contract tests will check the format of the events. A small number of tests will use the real broker and the complete system.

## Factors

- Tests of Authors alone must not need a broker or other services.
- Each endpoint must have at least one passing and one failing case.
- An incompatible event must fail the build before deployment.
- Duplicate, old and delayed events must be tested.
- The Top 5 query depends on the current date, so tests must control the date.
- Query data is updated after a short time, so tests cannot expect an immediate result.

## Solution

| Decision | What will be done | Related patterns |
|---|---|---|
| TST-AUT-01 | External dependencies will be behind interfaces. | Database per service, Message broker |
| TST-AUT-02 | Tests will be divided into levels. | All patterns |
| TST-AUT-03 | The command and query sides will be tested separately. | CQRS, Polyglot persistence |
| TST-AUT-04 | Contract tests will check the events. | Domain events |
| TST-AUT-05 | Messaging tests will use a real broker. | Message broker, Outbox |
| TST-AUT-06 | Saga steps will be tested with success and failure. | Saga |
| TST-AUT-07 | The same API tests will run on the monolith and on Authors. | Strangler fig |

### TST-AUT-01 — Interfaces and controlled inputs

The event publisher, repositories and photo storage will be behind interfaces. Tests will be able to replace them with test doubles. The current date will come from a clock that tests can control.

### TST-AUT-02 — Test levels

| Order | Level | What will be tested | What will be needed |
|---|---|---|---|
| 1 | Class | One class at a time, including the rules of `Author`. | Test doubles only. |
| 2 | Mutation | Whether the class tests detect small changes in the code. | The class tests. |
| 3 | Service | The Authors API with its real classes and databases. | The embedded databases of the `local` profile and a test double for the publisher. |
| 4 | Contract | The format of published and consumed events. | The event schemas. |
| 5 | Messaging | The delivery of events. | RabbitMQ, PostgreSQL and MongoDB in containers. |
| 6 | System | Complete requests through the gateway. | All services in containers. |

Levels 1 to 4 will run on every build. Levels 5 and 6 will run in separate stages because they are slower.

### TST-AUT-03 — Command and query sides

- **Command side:** tests will send a request and check the saved author, the response and the event in the outbox.
- **Query side:** tests will add author, book and lending data and then check the query results. They will not need Books or Lending.

The repositories will also be tested with PostgreSQL and MongoDB in containers, because H2 may behave differently from PostgreSQL.

### TST-AUT-04 — Event contracts

Each event version will have a schema shared by the publisher and its consumers. The tests will check that:

- `AuthorCreated`, `AuthorUpdated` and `AuthorDeleted` follow their schemas.
- Authors can read the book and lending events it consumes.
- An event with a new optional field is accepted.
- An event without a mandatory field is rejected.

### TST-AUT-05 — Messaging behaviour

| Case | Expected result |
|---|---|
| The same event arrives twice. | The data changes only once. |
| An older event arrives after a newer one. | The newer data is kept. |
| The broker stops while an author is being updated. | The event stays in the outbox and is sent when the broker returns. |
| An invalid message arrives. | The message goes to the dead-letter queue. |
| Saving an author fails. | Neither the author nor the event is saved. |

Tests will wait until the expected result appears or a time limit is reached. They will not use fixed waiting times.

### TST-AUT-06 — Saga steps

No process in the requirements involves Authors yet, so a test process will be used. It will check that Authors completes its step and undoes it when a later step fails. Repeating the same command must not repeat the change.

### TST-AUT-07 — Migration from the monolith

The same API tests will run on the monolith and on Authors. The responses must be equivalent. This will show that clients are not affected when the gateway starts sending requests to Authors.

## Motivation and trade-offs

| Scenario | How the design supports it |
|---|---|
| QAS9 — Service in isolation | Test doubles and embedded databases will replace the external dependencies. |
| QAS10 — Event contracts | The build will fail when an event does not follow its schema. |
| QAS11 — Messaging guarantees | Delivery problems will be created on purpose with a real broker. |
| QAS12 — Multi-service processes | The success and failure of each saga step will be tested. |

The main costs are:

- Several test levels will need to be maintained.
- Test doubles may behave differently from the real dependencies.
- Tests with containers will be slower and will need Docker.
- The event schemas will need to be updated with each new version.

## Alternatives

- **Only system tests:** they check the real behaviour, but they are slow and make it hard to find the cause of a failure. They do not respect QAS9.
- **Only tests with test doubles:** they are fast, but they do not prove that events are delivered correctly. They do not respect QAS11.
- **Tests at different levels (selected):** most tests are fast and the main risks are tested with real dependencies, but there are more types of tests to maintain.

## Pending issues

- Choose the tools for the schemas and containers.
- Define the minimum results for code coverage and mutation tests.
- Define the time limit for messaging tests.

## Verification

These quality attribute scenarios will be considered during the implementation and verified after it has been completed.

- **QAS9:** run the class and service tests without a broker or other services. All tests must pass and each endpoint must have a passing and a failing case.
- **QAS10:** remove a mandatory field from an event. The build must fail.
- **QAS11:** run all cases in TST-AUT-05 with a real broker. Each case must have the expected result.
- **QAS12:** run the test process with success and with a failing step. No service can be left with a partial change.
- **Regression:** all existing tests must pass.

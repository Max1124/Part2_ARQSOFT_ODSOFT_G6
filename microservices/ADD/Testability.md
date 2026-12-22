# ADD — Testability

Requirements and scenarios: [ADD.md](ADD.md).
Extensibility and configurability designs this document builds on: [Extensibility.md](Extensibility.md), [Configurability.md](Configurability.md).
Organization follows the faculty material *Something about Attribute-Driven Design 0.9*, Steps 1–8.
Detailed rationale is recorded in the [technical memo](Technical%20Memos/Testability/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### Authors

Authors must be tested alone and must also be proven to work with the broker and the other services. The drivers are QAS9, QAS10, QAS11 and QAS12. The related requirements are AUT-FR1 to AUT-FR8, X-FR1 and X-FR2.

### Current limitations

#### Authors

These limitations come from the monolith and the new architecture. The design must solve them.

- In the monolith, author queries read the book and lending tables directly, so they cannot be tested alone.
- Events arrive after a short time, so a test cannot expect an immediate result.
- The Top 5 query depends on the current date, so its result changes with time.
- Broker failures are difficult to repeat without a controlled environment.

### SUT convention for this project

#### Authors

The SUT is the part of the system that is being tested. Each test must declare its SUT.

- **Class test:** the SUT is one class. All other classes with behaviour are replaced by test doubles.
- **Service test:** the SUT is the complete Authors service. The broker and other services are not used.
- **Messaging test:** the SUT is Authors with a real broker and real databases.
- **System test:** the SUT is the complete system, accessed through the gateway.

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — Authors | Test Authors alone and prove that its events are correct and delivered. | QAS9, QAS10, QAS11, QAS12. Related: AUT-FR1 to AUT-FR8, X-FR1, X-FR2. | Interfaces, test doubles, controlled clock, event schemas, containers, test levels |

### Iteration 1

#### Authors

The goal is to find most errors with fast tests and use slower tests only for the main risks. QAS9 comes first because the other levels depend on correct classes. QAS10, QAS11 and QAS12 then add contracts, messaging and complete processes.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to analyse

#### Authors

- **`Author` and its rules:** can be tested without a database.
- **Command side:** needs control over the database and the event publisher.
- **Query side:** needs prepared author, book and lending data.
- **Outbox publisher and event receiver:** need control over broker failures and the order of events.
- **Event contracts:** need a schema that both sides can check.
- **Saga step handler:** needs control over the failure of a later step.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### Authors

Question: how should Authors be tested?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — Only system tests | All tests use the complete system. | They check the real behaviour. | They are slow and make it hard to find the cause of a failure. They do not respect QAS9. |
| B — Only tests with test doubles | All external dependencies are replaced. | They are fast and simple to repeat. | They do not prove that events are delivered. They do not respect QAS11. |
| C — Tests at different levels | Most tests use test doubles and a few use real dependencies. | They are mostly fast and the main risks are also tested. | There are more types of tests to maintain. |

### Selected alternative

#### Authors

Alternative C was selected. It is the only alternative that supports QAS9, QAS10, QAS11 and QAS12.

#### Selected catalogue tactics

##### Authors

| Tactic | Use in Authors | Drivers |
|---|---|---|
| Abstract data sources | Repositories are behind interfaces, so tests can prepare the data. | QAS9 |
| Limit nondeterminism | Tests control the clock and the order of events. | QAS9, QAS11 |
| Limit structural complexity | The command and query sides are tested separately. | QAS9 |
| Sandbox | Containers give each test run its own broker and databases. | QAS11, QAS12 |
| Executable assertions | Schemas check the format of each event. | QAS10 |

### Supporting tactics

#### Authors

- **Dependency injection:** classes receive their dependencies, so tests can replace them.
- **Test doubles:** a double of the publisher records the events that Authors would send.
- **Mutation testing:** small changes in the code show if the class tests can detect errors.

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### Authors

| ID | Design decision | Rationale |
|---|---|---|
| TST-AUT-01 | External dependencies will be behind interfaces and the date will come from a controlled clock. | Classes can be tested alone (QAS9). |
| TST-AUT-02 | Tests will be divided into six levels. | A failure is easier to find. |
| TST-AUT-03 | The command and query sides will be tested separately. | Queries can be tested without Books or Lending (QAS9). |
| TST-AUT-04 | Contract tests will check published and consumed events. | An incompatible change fails the build (QAS10). |
| TST-AUT-05 | Messaging tests will use a real broker. | Delivery problems cannot be proven with test doubles (QAS11). |
| TST-AUT-06 | Saga steps will be tested with success and failure. | No partial change can remain (QAS12). |
| TST-AUT-07 | The same API tests will run on the monolith and on Authors. | Clients are not affected by the migration. |

### Constraints

#### Authors

| ID | Constraint | Origin |
|---|---|---|
| CON-TST-AUT-1 | Class, service and contract tests do not use a broker or other services. | QAS9 |
| CON-TST-AUT-2 | Each endpoint has at least one passing and one failing case. | QAS9 |
| CON-TST-AUT-3 | Messaging and system tests run in separate stages. | QAS11 |
| CON-TST-AUT-4 | Tests do not use fixed waiting times. | Design decision |
| CON-TST-AUT-5 | Each test prepares its own data. | Design decision |

### Responsibility assignment rationale

#### Authors

| Element | Responsibility | Related drivers |
|---|---|---|
| Publisher interface | Allow tests to record events without a broker. | QAS9 |
| Repository interfaces | Allow tests to replace or prepare the data. | QAS9 |
| Controlled clock | Give tests a fixed date. | QAS9 |
| Event schemas | Define the correct format of each event version. | QAS10 |
| Test containers | Provide a real broker and real databases. | QAS11 |
| Test process | Provide a saga with a step in Authors. | QAS12 |

### Connection of elements — Interface contracts

#### Authors

| Boundary | What the test controls | What the test observes |
|---|---|---|
| Authors API | The request, user role and prepared data | The status code, response and `ETag` |
| Event publisher | A test double or a real broker | The events that were published |
| Event receiver | The content, order and repetition of events | The query data and the dead-letter queue |
| Clock | The current date | The lendings included in the Top 5 |
| Saga step handler | The command and the failure of a later step | The completed or undone change |

### SUT boundaries and test categories

#### Authors

| Order | Level | SUT | Controlled outside the SUT | Stage |
|---|---|---|---|---|
| 1 | Class | One class, including `Author` | All dependencies | Every build |
| 2 | Mutation | The classes tested in level 1 | All dependencies | Every build |
| 3 | Service | The Authors service with embedded databases | Publisher double and prepared event data | Every build |
| 4 | Contract | The published and consumed events | Event schemas and example events | Every build |
| 5 | Messaging | Authors with RabbitMQ, PostgreSQL and MongoDB | The other services | Integration stage |
| 6 | System | The complete system through the gateway | Only the test data | System stage |

### Planned cases — Arrange, Act, Assert

#### Authors — API

| Case | Arrange | Act | Assert |
|---|---|---|---|
| AUT-FR1, passing | Prepare a valid name and biography. | Register the author. | The response is 201 and `AuthorCreated` is saved in the outbox. |
| AUT-FR1, failing | Prepare a request without a name. | Register the author. | The response is 400 and no event is saved. |
| AUT-FR2, passing | Save an author and read its `ETag`. | Update the name with that `ETag`. | The response is 200 and `AuthorUpdated` is saved in the outbox. |
| AUT-FR2, failing | Save an author and update it once. | Update it again with the old `ETag`. | The response is 409 and the author does not change. |
| AUT-FR3, passing | Save an author. | Get the author by number. | The response is 200 and shows the correct data. |
| AUT-FR3, failing | Choose a number that does not exist. | Get the author by number. | The response is 404. |
| AUT-FR4, passing | Prepare two authors with different names. | Search for one name. | Only the matching author is returned. |
| AUT-FR4, failing | Prepare a request without a name. | Search for authors. | The response is 400. |
| AUT-FR5, passing | Save an author with a photo. | Get the photo and then delete it. | The photo is returned and is then removed. |
| AUT-FR5, failing | Save an author without a photo. | Delete the photo. | The response is 404. |
| AUT-FR6, passing | Prepare an author with more books than one page can show. | Get the first page of books. | Only the books of the first page are returned. |
| AUT-FR6, failing | Choose a number that does not exist. | Get the books of the author. | The response is 404. |
| AUT-FR7, passing | Prepare a book with two authors. | Get the co-authors of one of them. | The other author and the shared book are returned. |
| AUT-FR7, failing | Choose a number that does not exist. | Get the co-authors. | The response is 404. |
| AUT-FR8, passing | Fix the date and prepare lendings inside and outside the last year. | Get the Top 5. | Only the lendings of the last year are counted. |
| AUT-FR8, failing | Prepare no lendings. | Get the Top 5. | The response is 404. |

#### Authors — Events and processes

| Case | Arrange | Act | Assert |
|---|---|---|---|
| New optional field | Prepare a valid event with one more field. | Check and apply the event. | The event is accepted and the new field is ignored. |
| Missing mandatory field | Prepare an event without the author number. | Check the event. | The event is rejected. |
| Duplicate event | Apply an event. | Send the same event again. | The data does not change. |
| Old event | Apply a new event. | Send an older event. | The newer data is kept. |
| Broker stopped | Stop the broker. | Update an author and start the broker. | The event is sent after the broker returns. |
| Invalid message | Prepare a message with a wrong format. | Send the message. | The message goes to the dead-letter queue. |
| Failed transaction | Force an error while the event is being saved. | Update an author. | Neither the author nor the event is saved. |
| Saga completed | Prepare the test process. | Run all steps. | The Authors change is kept. |
| Saga undone | Make a later step fail. | Run the test process. | The Authors change is undone. |

### Tools and acceptance evidence

#### Authors

| Level | Tools | Acceptance evidence |
|---|---|---|
| Class | JUnit and Mockito | All tests pass and code coverage is recorded. |
| Mutation | PIT | The mutation result is recorded. |
| Service | Spring Boot Test | Each endpoint has a passing and a failing case. |
| Contract | To be chosen | An incompatible event fails the build. |
| Messaging | To be chosen | All messaging cases have the expected result. |
| System | Docker Compose | The complete process passes through the gateway. |

### Technical Memo

[Testability — Authors microservice](Technical%20Memos/Testability/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
| | | Authors — QAS9: interfaces and test doubles allow the service to be tested alone. |
| | Authors — QAS10: the contract tests are defined, but the tool is not chosen yet. | |
| | Authors — QAS11: the cases are defined, but the tool and time limit are not chosen yet. | |
| | Authors — QAS12: a test process is planned because no process in the requirements uses Authors. | |

### Analysis — Iteration 1

#### Authors

- **Goal:** the design allows Authors to be tested alone and with its real dependencies.
- **Trade-off:** fast and slow tests complete each other, but there are more tests to maintain.
- **Risk:** test doubles may hide connection errors. Messaging and system tests will reduce this risk.
- **Verification:** the checks in the technical memo will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### Authors

- Choose the tools for the contract and messaging tests.
- Define the minimum results for code coverage and mutation tests.
- Define the time limit for messaging tests.
- Update the Kanban after the implementation and its tests.

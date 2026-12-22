# ADD — Extensibility

Requirements and scenarios: [ADD.md](ADD.md).
Organization follows the faculty material *Something about Attribute-Driven Design 0.9*, Steps 1–8.
Detailed rationale is recorded in the [technical memo](Technical%20Memos/Extensibility/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### Authors

Authors must be able to gain new fields, queries, consumers and multi-service processes without changes in services that are not involved. The drivers are QAS1, QAS2, QAS3 and QAS4. The related requirements are AUT-FR1 to AUT-FR8 and X-FR1 to X-FR3.

### Variation and evolution points

#### Authors

- **Data:** new optional fields, such as nationality.
- **Queries:** new ways to read author data, such as the authors of a genre.
- **Consumers:** new services that need author events.
- **Processes:** new processes that need a step in Authors.

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — Authors | Allow Authors to grow without changing services that are not involved. | QAS1, QAS2, QAS3, QAS4. Related: AUT-FR1 to AUT-FR8, X-FR1 to X-FR3. | Strangler fig, Database per service, CQRS, Polyglot persistence, Message broker, Domain events, Outbox, Saga |

### Iteration 1

#### Authors

The goal is to separate Authors from the monolith and prepare it for future changes. QAS1 and QAS3 are the main drivers because other services depend on author events. QAS2 and QAS4 complete the iteration.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### Authors

- **Gateway route:** decides if `/api/authors` goes to the monolith or to Authors.
- **Author commands:** create and update authors.
- **Author queries:** answer the name search, books, co-authors and Top 5 queries.
- **Author data:** leaves the shared database of the monolith.
- **Event publishing:** tells other services what happened in Authors.
- **Event receiving:** updates the query data with author, book and lending events.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### Authors

Question: how should Authors share data with other services?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — Shared database | All services use the same tables. | Queries are simple and data is always current. | A table change can break several services. It does not respect X-FR2. |
| B — Synchronous REST calls | Authors asks Books and Lending for data during each request. | Data is always current and is not repeated. | Authors depends on other services being available. It does not respect QAS2. |
| C — Events with local copies | Services publish events and keep copies of the data they need. | Services can change independently. | Data takes a short time to become consistent and is stored more than once. |

### Selected alternative

#### Authors

Alternative C was selected. New consumers can subscribe to events without changes to Authors, and new queries can use local data. This supports QAS1, QAS2 and QAS3.

#### Selected tactics

##### Authors

| Tactic | Use in Authors | Drivers |
|---|---|---|
| Split module | Authors leaves the monolith. Commands and queries are also separated. | QAS2 |
| Encapsulate | Other services only see the API and the events. They never see the database. | QAS1 |
| Use an intermediary | The gateway separates clients from services. The broker separates publishers from consumers. | QAS3 |
| Restrict dependencies | Authors does not call Books or Lending to answer a query. | QAS2 |
| Defer binding | Consumers subscribe to events without being known by Authors. | QAS3 |

### Supporting tactics

#### Authors

| Pattern | Use in Authors |
|---|---|
| Strangler fig | Moves Authors out of the monolith gradually. |
| Database per service | Gives Authors its own data. |
| CQRS | Separates changes from complex queries. |
| Polyglot persistence | Uses PostgreSQL for changes and MongoDB for queries. |
| Message broker | Delivers events through RabbitMQ. |
| Domain events | Describe what happened, using the past tense. |
| Outbox | Saves the author and its event together. |
| Saga | Coordinates processes that change several services. |

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### Authors

| ID | Design decision | Rationale |
|---|---|---|
| EXT-AUT-01 | The gateway will send `/api/authors` to the new service. | Clients keep the same URLs during the migration. |
| EXT-AUT-02 | Only Authors will access its databases. | Tables can change without breaking other services. |
| EXT-AUT-03 | Commands and complex queries will use separate models. | A new query does not change the command side (QAS2). |
| EXT-AUT-04 | PostgreSQL will store authors and MongoDB will store query data. | Each database suits the work of its side. |
| EXT-AUT-05 | RabbitMQ will deliver events, and each consumer will declare its own queue. | A new consumer does not change Authors (QAS3). |
| EXT-AUT-06 | Authors will publish `AuthorCreated`, `AuthorUpdated` and `AuthorDeleted`. | Consumers know exactly what happened. New fields are optional (QAS1). |
| EXT-AUT-07 | The author and its event will be saved in the same transaction. | No event is lost when the broker is down. |
| EXT-AUT-08 | Authors will add only its own step to a saga. | Services that are not involved do not change (QAS4). |

### Constraints

#### Authors

| ID | Constraint | Origin |
|---|---|---|
| CON-AUT-1 | Client URLs and existing behaviour stay the same. | NFR for API clients and X-FR3 |
| CON-AUT-2 | Only Authors creates or changes authors. | X-FR1 |
| CON-AUT-3 | A service never reads the database of another service. | X-FR2 |
| CON-AUT-4 | Events have a version and remain compatible within that version. | X-FR2 and QAS1 |
| CON-AUT-5 | Authors does not call other services to answer a query. | QAS2 |

### Responsibility assignment rationale

#### Authors

| Element | Responsibility | Related drivers |
|---|---|---|
| Gateway | Send `/api/authors` to the correct destination. | CON-AUT-1 |
| Command side | Create and update authors. Return author details and photos. | AUT-FR1, AUT-FR2, AUT-FR3, AUT-FR5 |
| Query side | Answer the name search, books, co-authors and Top 5 queries. | AUT-FR4, AUT-FR6, AUT-FR7, AUT-FR8, QAS2 |
| Command database (PostgreSQL) | Store authors and the outbox. | X-FR1 |
| Query database (MongoDB) | Store the data needed by the queries. | QAS2 |
| Outbox publisher | Send saved events to the broker. | X-FR2, QAS3 |
| Event receiver | Update the query data and ignore duplicate or old events. | X-FR2 |
| Saga step handler | Complete or undo the Authors step of a process. | QAS4 |

### Connection of elements — Interface contracts

#### Authors

| Boundary | Input | Output / obligation |
|---|---|---|
| Authors API | Requests to `/api/authors` | The same responses that clients receive from the monolith. |
| Author events | An author was created, updated or deleted. | One event with the author number, version, name and biography. |
| Book events | A book was created, updated or deleted. | The books and co-authors in the query data are updated. |
| Lending events | A lending was created. | The Top 5 data is updated. |
| Event replay | A request from the Administrator | Past events are sent again. Consumers ignore the events they already applied. |
| Saga command | A request to complete or undo a step | An event that reports the success or failure of the step. |

The author events use the following routing keys on the `LMS.events` exchange.

| Event | Routing key |
|---|---|
| `AuthorCreated` | `authors.author.created.v1` |
| `AuthorUpdated` | `authors.author.updated.v1` |
| `AuthorDeleted` | `authors.author.deleted.v1` |

### Technical Memo

[Extensibility — Authors microservice](Technical%20Memos/Extensibility/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
| | | Authors — QAS1: new fields are optional in the events. |
| | | Authors — QAS2: new queries change only the query side. |
| | | Authors — QAS3: new consumers use their own queue and replay. |
| | Authors — QAS4: the saga step is defined, but no process in the requirements uses it. | |

### Analysis — Iteration 1

#### Authors

- **Goal:** the design allows Authors to grow without changing services that are not involved.
- **Trade-off:** services are independent, but query data may be out of date for a short time.
- **Risk:** a new query may need data that is not in the events. In that case, the service that owns the data must add an optional field to its event.
- **Verification:** the checks in the technical memo will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### Authors

- Define how existing author data will be moved from the monolith.
- Add a requirement for deleting an author to [ADD.md](ADD.md), because `AuthorDeleted` needs one.
- Update the Kanban after the implementation and its tests.

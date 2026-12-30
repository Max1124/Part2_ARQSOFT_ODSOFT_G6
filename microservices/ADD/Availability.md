# ADD — Availability

Requirements and scenarios: [ADD.md](ADD.md).
The decisions apply to all services: Authors, Books, Genres, Readers, Lending and Users/Auth. Each service will have a technical memo with its own details. The first one is the [Authors memo](Technical%20Memos/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### All services

Each service must keep working when one of its instances, another service or the broker stops, and when a new version is deployed. The drivers are AV1, AV2, AV3 and AV4. The related requirements are NFR1, NFR4, NFR8 and X-FR1 to X-FR3.

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — All services | Limit the effect of a failure and recover without help. | AV1, AV2, AV3, AV4. Related: NFR1, NFR4, NFR8, X-FR1 to X-FR3. | CQRS, health check, automatic restart, local copies, Outbox, start before stop |

### Iteration 1

#### All services

The goal is to keep a failure in one place. AV1 and AV3 come first because a lost instance or a lost event has the greatest effect. AV2 and AV4 complete the iteration.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### All services

- **Command instance:** the only one that changes the data of the service.
- **Query instance:** the only one that answers reads in normal operation.
- **Outbox publisher:** keeps events while the broker is down.
- **Event receivers:** update the local copies.
- **Gateway routes:** send requests only to instances that accept them.
- **Calls to external providers:** are used by Books (book data), Readers (quotes) and Lending (notifications).

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### All services

Question: how should the two instances of each service be used?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — One instance for everything | One process handles reads and changes. | It uses the least memory. | One failure stops the whole service. |
| B — Two equal instances | Both handle reads and changes. | One replaces the other after a crash. | Reads and changes cannot grow separately. |
| C — One command and one query instance | Each instance has its own role. | A failure stops only one role. Each role can grow separately. | One role is not available until its instance restarts. |

### Selected alternative

#### All services

Alternative C was selected. A failure affects only reads or only changes, and the same separation supports performance and scalability. The time to restart is accepted and is limited by AV1.

#### Selected tactics

##### All services

| Tactic | Use in each service | Drivers |
|---|---|---|
| Monitor | A health check shows if each instance is working. | AV1 |
| Restart | Docker restarts an instance that stops unexpectedly. | AV1 |
| Degradation | One role keeps working when the other stops. | AV1 |
| Maintain multiple copies of data | Queries use local copies and not other services. | AV2 |
| Retry | Events and connections are tried again after a temporary failure. | AV3 |
| Transactions | The data and its event are saved together. | AV3 |
| Software upgrade | The new instance starts before the old one stops. | AV4 |

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### All services

| ID | Design decision | Rationale |
|---|---|---|
| MS-02 | Each service will have one command instance and one query instance. | A failure stops only one role. |
| MS-05 | The data and its event will be saved in the same transaction. | No event is lost when the broker is down. |
| MS-06 | Queries will use only the data and copies of the service itself. | A service does not depend on the others being available. |
| MS-07 | Docker will restart an instance that stops unexpectedly. Login tokens will be checked inside each service. | Recovery does not need the Administrator, and users who are logged in do not depend on Users/Auth. |
| MS-08 | A new instance will start before the old one stops. | Clients are not affected by a deployment. |

### Constraints

#### All services

| ID | Constraint | Origin |
|---|---|---|
| CON-AV-1 | Neither instance calls the other. | AV1 |
| CON-AV-2 | A service does not call other services to answer a request. Processes that change several services use events. | AV2 |
| CON-AV-3 | Consumers ignore duplicate and old events. | AV3 |
| CON-AV-4 | Calls to external providers have a time limit, and their failure does not stop the rest of the service. | AV2 |
| CON-AV-5 | Changes to the databases are compatible with the previous version. | AV4 |

### Responsibility assignment rationale

#### All services

| Element | Responsibility | Related drivers |
|---|---|---|
| Docker | Restart an instance that stops. | AV1 |
| Gateway | Send requests to instances that accept them. Answer with status 503 when there are none. | AV1, AV4 |
| Command instance | Save changes and their events. | AV3 |
| Outbox publisher | Send the events when the broker is available. Reserve each event before sending it. | AV3, AV4 |
| Query instance | Answer reads from its own data. | AV2 |

### Connection of elements — Interface contracts

#### All services

| Boundary | Input | Output / obligation |
|---|---|---|
| Health check | A request from Docker or the gateway | The instance reports if it is ready. |
| Broker | The broker is down. | Changes are accepted and their events are kept. |
| Deployment | A new version of one instance | The old instance finishes its requests before it stops. |

The table shows what each service needs from the others. This data will be kept as local copies.

| Service | Data needed from other services | Effect when those services stop |
|---|---|---|
| Authors | Books, genres and lendings | Authors keeps working with the last copies. |
| Books | Authors, genres, lendings and reader interests | Books keeps working with the last copies. |
| Genres | Books, lendings and reader interests | Genres keeps working with the last copies. |
| Readers | Genres, books and lendings | Readers keeps working, but new accounts wait for Users/Auth. |
| Lending | Books and readers | Lending keeps working with the last copies. |
| Users/Auth | None for its own functions | New logins fail when Users/Auth itself stops. |

### Technical Memos

- [Authors microservice](Technical%20Memos/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
|  | AV1: an instance restarts without help, but its role is not available until then. |  |
|  |  | AV2: queries use local copies. |
|  |  | AV3: the outbox keeps the events. |
|  |  | AV4: the new instance starts before the old one stops. |

### Analysis — Iteration 1

#### All services

- **Goal:** the design keeps a failure in one role and recovers without help.
- **Trade-off:** one instance per role uses less memory, but it cannot replace a stopped instance immediately.
- **Risk:** the database servers and the broker have only one instance. A failure of a database server affects one role in every service that uses it.
- **Risk:** the copies may be out of date while the broker is down. A command that depends on a copy, such as a new lending, may use old data.
- **Verification:** the checks in the technical memo of each service will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### All services

- Decide if the database servers and the broker need a second instance.

# ADD
This file details the ADD process used to migrate from a Monolith architecture to Microservices.

## Design iterations

- [Extensibility — roadmap and iterations](Extensibility.md): 
- 
- [Testability — roadmap and iterations](Testability.md):
- 
- [Configurability — roadmap and iterations](Configurability.md): 
- 
## Requirements
Below are listed the non-functional and functional requirements

### Non-functional requirements
- The system must improve its availability.
- The system must increase the performance by 25% when in high demand (i.e. >Y requests/period).
- The system must use hardware parsimoniously, according to the runtime demanding of the system. Demanding peaks of >Y requests/period occur seldom.
- The software clients should not be affected by the changes (if any) in the API, except in extreme  cases.
- The system must adhere to the company’s SOA strategy of API-led connectivity

### Functional requirements
Existing functionality is preserved: client endpoints, roles and behaviour stay the same (NFR "clients should not be affected"). Each requirement is grouped under the microservice that owns it. Sprint 1 capabilities (US1–US14) remain applicable and keep their Sprint 1 IDs.

#### Authors
- AUT-FR1: As a Librarian, I want to register an author with name, biography and an optional photo.
- AUT-FR2: As a Librarian, I want to update any author data except the author number, and clear optional data (conditional update with `If-Match`).
- AUT-FR3: As a Reader or Librarian, I want to know an author's details given the author number.
- AUT-FR4: As a Reader or Librarian, I want to search authors by name.
- AUT-FR5: As a Reader or Librarian, I want to get an author's photo. As a Librarian, I want to delete it.
- AUT-FR6: As a Reader, I want to know the books of an author, paginated.
- AUT-FR7: As a Reader, I want to know the co-authors of an author and the books written together, paginated.
- AUT-FR8: As a Reader, I want to know the Top 5 authors with the most lent books in the last year.

#### Books
- BOK-FR1: As a Librarian, I want to register a book with an optional photo.
- BOK-FR2: As a Librarian, I want to update a book (conditional update).
- BOK-FR3: As a Reader or Librarian, I want to know a book's details given its ISBN.
- BOK-FR4: As a Reader or Librarian, I want to get a book's photo. As a Librarian, I want to delete it.
- BOK-FR5: As a Reader or Librarian, I want to search books by title, genre or author name.
- BOK-FR6: As a Librarian, I want to know the Top 5 books lent.
- BOK-FR7: As a Reader, I want book suggestions based on my interests.
- BOK-FR8: As a Librarian, I want to know the average lending duration of a book.
- BOK-FR9: Sprint 1 bibliographic capabilities: US1 (create by ISBN), US2 (lookup by ISBN), US3 (merge sources), US4 (add sources), US5 (select sources at setup), including author confirmation before registration.

#### Genres
- GEN-FR1: As a Librarian, I want to list, create, rename and delete genres. A genre in use by books or reader interests cannot be deleted.
- GEN-FR2: As a Librarian, I want to know the Top 5 genres by number of books.
- GEN-FR3: As a Librarian, I want to know the average lendings per genre for a period.
- GEN-FR4: As a Librarian, I want to know the lendings per month in the last 12 months, by genre.
- GEN-FR5: As a Librarian, I want to know the average lending duration per genre per month, for a period.

#### Readers
- RDR-FR1: As an unregistered user, I want to register as a reader with an optional photo, GDPR consent and interests.
- RDR-FR2: As a Reader, I want to see and update my own data. As a Librarian, I want to see all readers or one reader by number.
- RDR-FR3: As a Librarian, I want to search readers by name, phone number or email.
- RDR-FR4: As a Reader or Librarian, I want to get a reader's photo. As a Reader, I want to delete my photo.
- RDR-FR5: As a Reader, I want to see my lendings of a given book.
- RDR-FR6: As a Librarian, I want to know the Top 5 readers, overall and per genre for a period.
- RDR-FR7: Sprint 1 US8: as a Reader, I want to choose my notification channels among those enabled.

#### Lending
- LEN-FR1: As a Librarian, I want to create a lending for a reader and a book.
- LEN-FR2: As a Reader or Librarian, I want to see a lending. As a Reader, I want to return my lending with an optional comment (conditional update).
- LEN-FR3: As a Reader, I want to renew my lending when the policy permits (Sprint 1 US14).
- LEN-FR4: As a Librarian, I want to search lendings, list overdue lendings and know the average lending duration.
- LEN-FR5: Fines are applied per day of delay.
- LEN-FR6: Sprint 1 capabilities: notifications US6, US7, US9 and lending policies US10, US11, US13.

#### Users/Auth
- USR-FR1: As a user, I want to log in and receive a JWT accepted by every service.
- USR-FR2: As an Administrator, I want to create, update, delete, get and search user accounts.
- USR-FR3: Reader credentials are created and changed only by Users/Auth, on request from Readers.

#### Cross-service requirements (introduced by the migration)
- X-FR1: Each service is the only one that creates or changes its own data. Other services keep read copies updated by events.
- X-FR2: Every change is published as a versioned event. A service never reads another service's database.
- X-FR3: The gateway keeps the existing URLs and routes each one to the owning service.

#### New functional requirements (Project 2)
- P2-FR1 (Student A): As a Librarian, I want to consolidate a redundant genre into another existing genre through a single request, so that catalogue classifications and readers' interests remain consistent. Involves Genres, Books and Readers.
- P2-FR2 (Student A): As a Librarian, I want to close a reader's membership and disable their user account through a single request. It must verify that the reader has no active loans, close the membership and disable the account, preserving the loan history. Involves Readers, Lending and Users/Auth.
- P2-FR3 (Student C): As a Librarian, I want to report the loss of a book copy on an active loan through a single request. It must close the loan with a loss outcome, mark the copy lost and unavailable, and block the reader from new loans, preserving the history. Involves Lending, Books and Readers.

## Quality Attribute Scenarios
The microservices architecture must support **Extensibility**, **Configurability** and **Testability**. The following scenarios make these qualities concrete and measurable. They apply to every service; Authors is used as the example. Measures are group targets until the PO confirms them.

### Extensibility

#### QAS1 – Adding a field to a service's data
**Related requirements:** AUT-FR1, AUT-FR2, X-FR2, NFR "clients should not be affected"

| Element | Statement |
|---|---|
| Stimulus | A new optional attribute must be stored and published (e.g., author nationality). |
| Stimulus source | Developer, following a request from library management. |
| Environment | Design and development time, with other services consuming the v1 events. |
| Artifact | Owning service's model, API views and event contract. |
| Response | The field is added to the owner and to its event as an optional field. The event stays compatible. Consumers that do not need it ignore it. |
| Response measure | 0 changes in other services or the gateway. Existing API responses keep their fields. 100% of existing tests pass. |

#### QAS2 – Adding a new query to a service
**Related requirements:** AUT-FR6–AUT-FR8, X-FR1, X-FR3

| Element | Statement |
|---|---|
| Stimulus | A new read endpoint is requested (e.g., authors of a genre). |
| Stimulus source | Developer, following a request from library management. |
| Environment | Design and development time. |
| Artifact | Controller, service, repository and read copies of the owning service. |
| Response | The query is answered from the service's own data and read copies, under its existing URL prefix. |
| Response measure | Changes only in that service. No new request-time call to another service. No gateway change. Existing endpoints unchanged. |

#### QAS3 – Adding a new consumer service
**Related requirements:** X-FR1, X-FR2

| Element | Statement |
|---|---|
| Stimulus | A new service (e.g., Reporting) needs data owned by others (e.g., authors and lendings). |
| Stimulus source | Developer of the new service. |
| Environment | Design and development time, with the other services in operation. |
| Artifact | Event contracts and broker bindings. |
| Response | The new service binds its own queue to the events and builds its read copies, using replay for past events. |
| Response measure | 0 code changes in the producing services. Replay of past events reaches the new consumer. |

#### QAS4 – Adding a new multi-service process
**Related requirements:** P2-FR1, P2-FR2, P2-FR3

| Element | Statement |
|---|---|
| Stimulus | A new process that changes data in several services through one request must be added (e.g., report a lost copy). |
| Stimulus source | Developer, following a request from library management. |
| Environment | Design and development time, with all services in operation. |
| Artifact | Process coordination (commands, events, compensation) and the handlers of the involved services. |
| Response | One service exposes the request and coordinates the steps. Each involved service adds only the handler for its own step. |
| Response measure | 0 changes in services not involved. Existing endpoints and events unchanged. 100% of existing tests pass. |

### Configurability

#### QAS5 – Scaling a service at deployment
**Related requirements:** NFR availability, performance under demand, parsimonious hardware

| Element | Statement |
|---|---|
| Stimulus | The Administrator wants N instances of a service during a peak and 1 otherwise (e.g., Authors). |
| Stimulus source | Administrator. |
| Environment | Deployment time. |
| Artifact | Deployment descriptor, gateway routing, the service's persistence. |
| Response | The instance count is set in deployment configuration. The gateway spreads requests across instances, which share the service's own database. |
| Response measure | 0 lines of source code changed. Data stays consistent across instances. Clients use the same URLs. |

#### QAS6 – Choosing persistence and broker at setup
**Related requirements:** X-FR1, X-FR2, NFR availability

| Element | Statement |
|---|---|
| Stimulus | The Administrator wants an embedded database for local work and a database server for deployment, and to point the service at a given broker. |
| Stimulus source | Administrator. |
| Environment | Setup / deployment time. |
| Artifact | External configuration (environment variables, profiles) of each service. |
| Response | Each service reads its database and broker settings at startup. Invalid or missing values stop startup with a message naming the setting. |
| Response measure | 0 lines of source code changed and no recompilation. Takes effect after one restart of that service only. |

#### QAS7 – Configuring messaging behaviour at setup
**Related requirements:** X-FR2, NFR availability

| Element | Statement |
|---|---|
| Stimulus | The Administrator wants to tune timeouts, prefetch and retry/dead-letter handling. |
| Stimulus source | Administrator. |
| Environment | Setup / deployment time. |
| Artifact | Messaging configuration of each service. |
| Response | The values are read at startup. Invalid messages still go to the dead-letter queue. |
| Response measure | 0 lines of source code changed. Takes effect after one restart. No event lost while the broker is down: the outbox keeps it. |

#### QAS8 – Keeping Sprint 1 setup configuration per owning service
**Related requirements:** BOK-FR9, RDR-FR7, LEN-FR6 (Sprint 1 US5, US9, US10)

| Element | Statement |
|---|---|
| Stimulus | The Administrator changes the bibliographic sources, notification channels or lending parameters. |
| Stimulus source | Administrator. |
| Environment | Setup / deployment time. |
| Artifact | External configuration of Books (sources) and Lending (channels, policy parameters). |
| Response | Only the owning service reads and validates that configuration. Invalid values stop that service's startup, as in Sprint 1. |
| Response measure | 0 lines of source code changed. Only the owning service restarts. Other services keep running. |

### Testability

#### QAS9 – Testing a service in isolation
**Related requirements:** AUT-FR1–AUT-FR8 (same for each service's FRs)

| Element | Statement |
|---|---|
| Stimulus | A developer needs to test one service's endpoints and rules (e.g., Authors). |
| Stimulus source | Developer / CI pipeline. |
| Environment | Development and CI, without the other services or a broker running. |
| Artifact | Controller, service and repository; event publisher behind an interface. |
| Response | The publisher and read copies are replaced by test doubles or seeded data. Tests check the API responses and the events the service would publish. |
| Response measure | 100% of these tests run without other services or a broker. Each endpoint has at least one passing and one failing case. |

#### QAS10 – Contract testing events between services
**Related requirements:** X-FR2, QAS1

| Element | Statement |
|---|---|
| Stimulus | A developer changes an event a service publishes or consumes. |
| Stimulus source | Developer / CI pipeline. |
| Environment | CI. |
| Artifact | Event contracts (v1) and the receivers that map them to read copies. |
| Response | Contract tests check published events against the schema, and consumed events against the read-copy mapping. |
| Response measure | An incompatible change fails the build before deployment. Invalid contracts are rejected in tests and go to dead letter. |

#### QAS11 – Testing messaging guarantees
**Related requirements:** X-FR1, X-FR2, NFR availability

| Element | Statement |
|---|---|
| Stimulus | A developer needs to verify delivery when events are duplicated, out of order, or the broker is down. |
| Stimulus source | Developer / CI pipeline. |
| Environment | Integration stage with a real broker in containers. |
| Artifact | Outbox, inbox, receivers and publishers. |
| Response | Tests send duplicates and old versions, and stop the broker during a write. |
| Response measure | Duplicates change nothing. Old versions are rejected. Events written while the broker is down are published after it returns. These tests run in a stage separate from the unit tests. |

#### QAS12 – Testing multi-service processes
**Related requirements:** P2-FR1, P2-FR2, P2-FR3

| Element | Statement |
|---|---|
| Stimulus | A developer needs to verify a process across services, including a failing step (e.g., closing a membership when the reader has an active loan). |
| Stimulus source | Developer / CI pipeline. |
| Environment | System test stage with all services, gateway and broker in containers. |
| Artifact | The coordinating service and the handlers of the involved services. |
| Response | Tests drive the process through the gateway and check the final state in every involved service. Failing steps are injected. |
| Response measure | Every process has a success and a failure test. After a failure, no service is left in a partial state. History records are preserved. |

## Prioritization
|Requirements|Risk/Difficulty|Importance/Probability|Priority|
|-|-|-|-|
|X-FR1|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|X-FR2|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|P2-FR2|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|P2-FR3|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|P2-FR1|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|Keep old functionality|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|X-FR3|<span style="color:green">Easy</span>|<span style="color:red">High</span>|<span style="color:yellow">2</span>|
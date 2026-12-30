# ADD
This file details the ADD process used to migrate from a Monolith architecture to Microservices.

## Design iterations

The documents below apply to all services: Authors, Books, Genres, Readers, Lending and Users/Auth.

- [Availability — roadmap and iterations](Availability.md)
- [Performance — roadmap and iterations](Performance.md)
- [Scalability — roadmap and iterations](Scalability.md)
- [Elasticity — roadmap and iterations](Elasticity.md)
- [Configurability — roadmap and iterations](Configurability.md)

Each service will also have a technical memo with its own details. Authors is the first one and serves as the baseline for the others.

- [Technical memo — Authors microservice](Technical%20Memos/Authors_Microservice.md)

### General design decisions
These decisions apply to every service. The documents above explain them.

| ID | Decision |
|---|---|
| MS-01 | The gateway keeps the URLs. It sends reads to the query instance and changes to the command instance. |
| MS-02 | Each service has one command instance and one query instance. |
| MS-03 | Each service has its own databases, with PostgreSQL for changes and MongoDB for queries. |
| MS-04 | Services share data through versioned events in RabbitMQ. |
| MS-05 | The data and its event are saved in the same transaction (Outbox). |
| MS-06 | Each service answers its queries from its own data and from local copies that are already prepared. |
| MS-07 | Docker restarts an instance that stops unexpectedly. |
| MS-08 | A new instance starts before the old one stops. |
| MS-09 | The Administrator adds a second query instance by hand during a peak. |
| MS-10 | Settings are kept outside the code and checked at startup. |
| MS-11 | Processes that change several services use a saga by choreography. |
| MS-12 | Each setting of the monolith is read only by the service that owns it. |

## Requirements
Below are listed the non-functional and functional requirements

### Non-functional requirements
- NFR1: The system must improve its availability. (brief)
- NFR2: The system must increase the performance by 25% when in high demand (i.e. >150 requests per second). (brief, with the value measured in the monolith)
- NFR3: The system must use hardware parsimoniously, according to the runtime demanding of the system. Demanding peaks of >150 requests per second occur seldom. (brief, with the value measured in the monolith)
- NFR4: The software clients should not be affected by the changes (if any) in the API, except in extreme cases. (brief)
- NFR5: The system must adhere to the company’s SOA strategy of API-led connectivity. (brief)
- NFR6: The system must preserve the existing functionality and configurability. (brief)
- NFR7: The performance must never be below that of the monolith. (group requirement)
- NFR8: Each service must have one command instance and one query instance in normal operation. (group requirement)
- NFR9: A change must appear in all queries within 5 seconds. This value will be revised if tests show that it cannot be met. (group proposal)

High demand means more than 150 requests per second. The monolith sustained this rate for 5 minutes with 2 CPUs and 1 GB of memory, and did not sustain 160. The k6 reports are linked in [Performance](Performance.md#evidence-of-the-monolith-limit). The value depends on the request mix of the test and still needs confirmation by the PO.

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
- AUT-FR9: As a Librarian, I want to delete an author. An author with books cannot be deleted.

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
- X-FR3: The gateway keeps the existing URLs and routes each one to the owning service. It sends reads to the query instance and changes to the command instance. Searches that use `POST` and the login only read data, so they also go to the query instance.

#### New functional requirements (Project 2)
- P2-FR1 (Student A): As a Librarian, I want to consolidate a redundant genre into another existing genre through a single request, so that catalogue classifications and readers' interests remain consistent. Involves Genres, Books and Readers.
- P2-FR2 (Student A): As a Librarian, I want to close a reader's membership and disable their user account through a single request. It must verify that the reader has no active loans, close the membership and disable the account, preserving the loan history. Involves Readers, Lending and Users/Auth.
- P2-FR3 (Student C): As a Librarian, I want to report the loss of a book copy on an active loan through a single request. It must close the loan with a loss outcome, mark the copy lost and unavailable, and block the reader from new loans, preserving the history. Involves Lending, Books and Readers.

## Quality Attribute Scenarios
The microservices architecture must improve **Availability**, **Performance**, **Scalability** and **Elasticity**, and keep the **Configurability** of the monolith. The following scenarios make these qualities concrete and measurable. They apply to every service, and Authors is used as the example. Each measure states its source.

### Availability

#### AV1 – An instance crashes
**Related requirements:** NFR1, NFR8

| Element | Statement |
|---|---|
| Stimulus | An instance stops unexpectedly. |
| Stimulus source | Hardware or software failure. |
| Environment | Normal operation, with one command instance and one query instance. |
| Artifact | The command or query instance of a service, and the gateway. |
| Response | The instance is restarted without help. The other instance keeps working. The gateway reports that the stopped role is not available. |
| Response measure | The instance accepts requests again within 60 seconds. 100% of the requests to the other role are not affected. |
| Source of measure | Group proposal. |

#### AV2 – Another service stops
**Related requirements:** NFR1, X-FR1, X-FR2

| Element | Statement |
|---|---|
| Stimulus | A service becomes unavailable (e.g., Books or Lending, while Authors is used). |
| Stimulus source | Failure of another service. |
| Environment | Normal operation. |
| Artifact | The remaining services and their copies of data. |
| Response | The remaining services answer with the last data that they received. |
| Response measure | 100% of the endpoints of the remaining services keep answering, except those that must change data in the stopped service. |
| Source of measure | Group proposal. |

#### AV3 – The broker stops during an update
**Related requirements:** NFR1, X-FR2

| Element | Statement |
|---|---|
| Stimulus | The broker stops while data is being changed (e.g., an author). |
| Stimulus source | Failure of the broker. |
| Environment | Normal operation. |
| Artifact | Event publishing and receiving. |
| Response | The service accepts the change, keeps the event and publishes it when the broker returns. |
| Response measure | 0 events lost. All copies are up to date within 60 seconds after the broker returns. |
| Source of measure | Group proposal. |

#### AV4 – A new version of a service is deployed
**Related requirements:** NFR1, NFR4, X-FR3

| Element | Statement |
|---|---|
| Stimulus | A new version of a service is deployed. |
| Stimulus source | Administrator. |
| Environment | Normal operation, with clients using the service. |
| Artifact | Service instances and gateway. |
| Response | The new instance starts and becomes ready before the old one stops. |
| Response measure | 0 failed requests. Clients use the same URLs. No other service is restarted. |
| Source of measure | Group proposal. |

### Performance

#### PF1 – High demand
**Related requirements:** NFR2

| Element | Statement |
|---|---|
| Stimulus | The system receives more than 150 requests per second. |
| Stimulus source | Users of all roles. |
| Environment | High demand, with the same data and total CPU as the monolith. |
| Artifact | All services. |
| Response | The requests are answered correctly. |
| Response measure | At least 25% more throughput than the monolith, which is 188 requests per second. 95% of the requests take less than 2 seconds. The memory used is recorded. |
| Source of measure | The 25% is from the brief. Using throughput is the group's reading of the brief. The 150 requests per second were measured in the monolith ([k6 report](../../performance/results/all-202612301525.md)) and still need confirmation by the PO. The 95% and 2 seconds are a group proposal based on the ADD case study slides. |

#### PF2 – Comparison with the monolith
**Related requirements:** NFR7

| Element | Statement |
|---|---|
| Stimulus | Users read and change data. |
| Stimulus source | Users of all roles. |
| Environment | Any level of demand that the monolith supports. |
| Artifact | All services. |
| Response | Each type of request is answered at least as well as in the monolith. |
| Response measure | For each operation, throughput is not lower and the 95th percentile of the response time is not higher than in the monolith. P2-FR1 to P2-FR3 are excluded because the monolith does not have them. |
| Source of measure | Group requirement. |

### Scalability

#### SC1 – Adding a query instance
**Related requirements:** NFR2, NFR3, NFR8

| Element | Statement |
|---|---|
| Stimulus | The query instances of a service grow from 1 to 2. |
| Stimulus source | Administrator. |
| Environment | High demand, with CPU available for the new instance. |
| Artifact | Query instances, query database and gateway. |
| Response | The gateway shares the reads between both instances. |
| Response measure | The read throughput of the service grows by at least 50%. Data stays consistent. 0 lines of source code changed. No other service is scaled. |
| Source of measure | Group proposal, to be confirmed by tests. |

### Elasticity

#### EL1 – Demand rises
**Related requirements:** NFR2, NFR3

| Element | Statement |
|---|---|
| Stimulus | Demand rises to 150 requests per second or more. |
| Stimulus source | Users of all roles. |
| Environment | Normal operation, with one command instance and one query instance. |
| Artifact | Query instances and gateway. |
| Response | The Administrator adds a second query instance by hand to each service that needs it. |
| Response measure | The new instance receives requests within 90 seconds after the command. 0 requests fail because of the change. |
| Source of measure | Group proposal. |

#### EL2 – Demand falls
**Related requirements:** NFR3, NFR8

| Element | Statement |
|---|---|
| Stimulus | Demand falls below 150 requests per second. |
| Stimulus source | Users of all roles. |
| Environment | End of a peak, with two query instances. |
| Artifact | Query instances and gateway. |
| Response | The Administrator removes the second query instance. It finishes its requests and stops. |
| Response measure | The service returns to one query instance within 5 minutes after the command. 0 failed requests. |
| Source of measure | Group proposal. |

### Configurability

#### QAS6 – Configuring a service at setup
**Related requirements:** X-FR1, X-FR2, NFR6

| Element | Statement |
|---|---|
| Stimulus | The Administrator changes the role of an instance, the databases, the broker, the photo folder or the messaging values. |
| Stimulus source | Administrator. |
| Environment | Setup / deployment time. |
| Artifact | External configuration (environment variables, profiles) of each service. |
| Response | Each instance reads its settings at startup. Invalid or missing values stop startup with a message naming the setting. |
| Response measure | 0 lines of source code changed and no recompilation. Only the affected instances are restarted. |
| Source of measure | Group proposal. |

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
| Source of measure | Group proposal. |

### Multi-service processes

#### QAS4 – Adding a new multi-service process
**Related requirements:** P2-FR1, P2-FR2, P2-FR3

| Element | Statement |
|---|---|
| Stimulus | A new process that changes data in several services through one request must be added (e.g., report a lost copy). |
| Stimulus source | Developer, following a request from library management. |
| Environment | Design and development time, with all services in operation. |
| Artifact | Saga events (start, result and revert) and the handlers of the involved services. |
| Response | One service exposes the request, publishes the start event and keeps the state of the process. Each involved service reacts to the events and adds only the handler for its own step. |
| Response measure | 0 changes in services not involved. Existing endpoints and events unchanged. 100% of existing tests pass. |
| Source of measure | Group proposal. |

#### QAS12 – Testing multi-service processes
**Related requirements:** P2-FR1, P2-FR2, P2-FR3

| Element | Statement |
|---|---|
| Stimulus | A developer needs to verify a process across services, including a failing step (e.g., closing a membership when the reader has an active loan). |
| Stimulus source | Developer / CI pipeline. |
| Environment | System test stage with all services, gateway and broker in containers. |
| Artifact | The service that starts the process and the handlers of the involved services. |
| Response | Tests drive the process through the gateway and check the final state in every involved service. Failing steps are injected. |
| Response measure | Every process has a success and a failure test. After a failure, no service is left in a partial state. History records are preserved. |
| Source of measure | Group proposal. |

## Prioritization
|Requirements|Risk/Difficulty|Importance/Probability|Priority|
|-|-|-|-|
|X-FR1|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|X-FR2|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|P2-FR2|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|P2-FR3|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|PF1|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|PF2|<span style="color:red">High</span>|<span style="color:red">High</span>|<span style="color:red">4</span>|
|P2-FR1|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|Keep old functionality|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|AV1|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|AV2|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|AV3|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|EL1, EL2|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|SC1|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|AV4|<span style="color:yellow">Medium</span>|<span style="color:red">High</span>|<span style="color:orange">3</span>|
|X-FR3|<span style="color:green">Easy</span>|<span style="color:red">High</span>|<span style="color:yellow">2</span>|
|QAS6, QAS8|<span style="color:green">Easy</span>|<span style="color:red">High</span>|<span style="color:yellow">2</span>|

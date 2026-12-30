# ADD1 — Iteration 1: Decomposition

**In short:** an entity gets a microservice when it can exist alone and has its own rules. This gives six services. Each one is divided into Command (C), which changes data, and Query (Q), which answers `GET`.

Requirements and scenarios: [ADD1.md](ADD1.md).

## Step 1 — Review inputs

P2 asks for capabilities that scale and evolve independently. Drivers: QAS9, NFR-4, NFR-5 and NFR-8. Class guidance: each microservice has a Command and a Query part.

## Step 2 — Goal

Decide which entities become microservices, who owns the data, and how they communicate.

## Step 3 — Element to decompose

The whole monolith. Its modules depend on each other in two ways:

- **Code:** Books imports classes of all the other main modules. Users imports none of them.
- **Tables:** Books, Authors, Genres, Readers and Lending read tables of other modules, for example for the Top 5 lists.

Most of this dependency is **reading**, not changing. This is why copies updated by events can replace it.

## Step 4 — Design concepts

### Criteria

An entity gets its own microservice if it **can exist alone, with its own rules**, and at least one of these is true: it is changed by a different actor, it has a different demand, or its failure should not stop the others.

| Entity | Exists alone? | Main reason to separate | Decision |
|---|---|---|---|
| `Book` | Yes | Highest demand: 35% of the requests in the k6 mix | **Books** |
| `Author` | Yes | Own identity, read by readers | **Authors** |
| `Genre` | Yes | Used by books and readers. Its failure must not stop them. | **Genres** |
| `ReaderDetails` | Yes | Changed by the reader | **Readers** |
| `Lending` | Yes | Own policies and periodic work | **Lending** |
| `User` | Yes | Holds the credentials. Login uses a lot of CPU. | **Users/Auth** |
| `Fine` | No | Exists only with a loan | In Lending |
| `Photo` | No | Belongs to a book, author or reader | With its owner |
| `AuthorCorrespondence` | No | Used only to register books | In Books |

Notifications stay in Lending and bibliographic sources stay in Books, because only these services use them.

### Alternatives

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| N1 — Two services: catalogue + lending, and users | Simple | A peak in searches still scales everything else. |
| N2 — Four services: one catalogue with books, authors and genres | Less hardware | A failure or update of genres stops the catalogue. |
| N3 — Six services | One owner for each entity. Each one is deployed and scaled alone. | More processes, messages and copies |

### Selected alternative — N3

It follows the criteria. Genres is the least obvious service, because it is small. It is separate because P2-FR1 changes books and readers, so it needs a coordinator that belongs to neither.

### Selected tactics

- **Increase Semantic Coherence:** each service has the rules of its entity.
- **Restrict Dependencies:** no service opens the database of another one.
- **Use an Intermediary:** the gateway for clients, RabbitMQ between services.
- **Abstract Common Services:** public events with a versioned contract.

Patterns: CQRS, strangler fig, database per service, domain events, outbox and inbox.

## Step 5 — Elements and responsibilities

### Design decisions

| ID | Design decision | Rationale | State |
|---|---|---|---|
| DEC-01 | Six microservices, by the criteria above. | Each part changes, fails and scales alone. | Exists |
| DEC-02 | Each service has two parts: C for `POST`, `PUT`, `PATCH` and `DELETE`, and Q for `GET`. | Reads and changes fail, scale and wait separately. | Missing |
| DEC-03 | Only C of the owner changes the data. Q and the other services keep copies, updated by events. | Replaces the reading of tables of other modules. | Exists between services. Missing for Q. |
| DEC-04 | The gateway keeps the URLs and chooses C or Q by the HTTP method. The APIs have three layers: experience, process and system. | Clients do not see the change (NFR-4, NFR-5). | Partial |
| DEC-05 | APIs and events change only by adding optional data. Consumers define contracts. | Two versions can work together (QAS9). | Partial |

### Command and Query

![Command and Query](Images/Deco-CommandQuery.png)

| Request | Goes to |
|---|---|
| `GET` | Q |
| `POST`, `PUT`, `PATCH`, `DELETE` | C |

The rule is the method, so it is easy to explain. Three cases need attention:

- **Searches with `POST`** (such as `POST /api/books/search`) go to C, which also has the data.
- **Login** is a `POST` and goes to UsersC. Passwords stay only there.
- **Two `GET` go to C**, because Q does not have the data: the lookup of an ISBN in external sources, and the state of a process.

### API-led connectivity

C2 asks to implement this constraint and to evaluate its trade-offs. Each API belongs to one layer:

| Layer | In the LMS | Example | Rule |
|---|---|---|---|
| Experience | Gateway | `GET /api/books` | Gives the clients the same URLs. It has no business rules. |
| Process | Orchestrators inside GenresC, ReadersC and LendingC | `POST /api/genres/{name}/consolidation` | Coordinates several services. It never writes in the data of another one. |
| System | APIs, commands and events of the six services | `PUT /api/books/{isbn}` | Owns the data and its rules. It can be used by any process. |

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| W1 — Clients call each service directly | Fewer elements | Each internal change affects the clients (NFR-4) |
| W2 — Process layer in the gateway | One place for everything | The gateway would have business rules and state |
| W3 — Process layer in separate services | The clearest separation | More processes in the same 2 CPUs (NFR-3) |
| **W4 — Process layer inside the service that starts the process (selected)** | Clear layers, without more processes | That service has two responsibilities. They stay in separate packages. |

- **Gain:** a new process uses the APIs that exist, and the clients do not know how many services there are.
- **Cost:** every request has one more step, the gateway (PERF-04), and the gateway is a single point of failure.
- **Limit:** there is only one kind of client, so the experience layer does not adapt the answers. It would be the place to do it for a mobile application, for example.

### The six microservices

| Service | Owns | C also does | Q answers with copies of |
|---|---|---|---|
| Books | Catalogue | ISBN lookup and registration, step of P2-FR1 | Authors, genres, readers, lendings |
| Authors | Authors | — | Books, lendings |
| Genres | Genres, and who uses them | Orchestrates P2-FR1 | Books, lendings |
| Readers | Profiles, interests, membership | Orchestrates P2-FR2, step of P2-FR1 | Genres, accounts, books, lendings |
| Lending | Loans, fines, policies | Orchestrates P2-FR3, step of P2-FR2, notifications | Books, readers |
| Users/Auth | Accounts | Login, step of P2-FR2 | None. It has no passwords. |

![Entities and their owners](Images/Deco-DataOwnership.png)

An arrow that crosses a border means that the service keeps a copy.

### Technical memo

[Service boundaries, Command and Query](Technical%20Memos/Decomposition/ServiceBoundaries.md): how the services exchange events without losing them, and when a service waits for another one.

## Step 6 — Views

[N2 logical](Images/ToBe-N2-Logical.png) and [N2 physical](Images/ToBe-N2-Physical.png), explained in [ADD1.md](ADD1.md#to-be-views).

## Step 7 — Analysis

| Partially addressed | Addressed in the design |
|---|---|
| QAS9: contract tests are missing | Data ownership, C and Q |

- **Trade-off:** each part is independent, but a change takes some seconds to reach Q and the other services.
- **Risk:** the services share the same Java model in one repository. The contracts are the protection.
- **Evidence:** the verification of 17 December 2026 checked separate databases, and repeated and old events ([README](../README.md)).

## Step 8 — Next

Continue with [Performance](Performance.md).

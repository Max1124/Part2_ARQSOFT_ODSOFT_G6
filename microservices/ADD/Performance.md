# ADD — Performance

Requirements and scenarios: [ADD.md](ADD.md).
The decisions apply to all services: Authors, Books, Genres, Readers, Lending and Users/Auth. Each service will have a technical memo with its own details. The first one is the [Authors memo](Technical%20Memos/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### All services

The system must answer 25% more requests than the monolith in high demand and must never perform below it. The drivers are PF1 and PF2. The related requirements are NFR2, NFR7, NFR9 and the queries of all services.

The monolith sustained 150 requests per second for 5 minutes, with 2 CPUs and 1 GB of memory. High demand is therefore more than 150 requests per second. The target of PF1 is 188 requests per second for the complete system. The target of each service depends on its share of the proposed request mix.

| Service | Share of the requests | Target (requests per second) |
|---|---|---|
| Books | 35% | 66 |
| Lending | 25% | 47 |
| Authors | 15% | 28 |
| Readers | 15% | 28 |
| Genres | 5% | 9 |
| Users/Auth | 5% | 9 |

### Evidence of the monolith limit

The limit was measured with k6 on 2026-12-30. The [test guide](../../performance/README.md) describes the environment and the limits of the test. The [k6 script](../../performance/k6/tests.js) and the [request mix](../../performance/k6/mix.json) are also available. Lendings rejected because of repeated numbers are shown separately in the reports and are not counted as failures.

| Report | Test | Result |
|---|---|---|
| [12:25](../../performance/results/all-202612301225.md) | 40 to 160 requests per second, 1 minute each | 160 failed. 12.0% of the requests were slow, failed or not sent. |
| [12:50](../../performance/results/all-202612301250.md) | 140 requests per second for 10 minutes, without a warm-up | It failed, with 31.5% of the requests over the limits. |
| [14:51](../../performance/results/all-202612301451.md) | 60 to 130 requests per second, 5 minutes each | All rates passed. |
| [15:25](../../performance/results/all-202612301525.md) | 60 to 150 requests per second, 5 minutes each | 150 passed, with a 95th percentile of 65 ms and 0.2% of the requests over the limits. |

In the 15:25 test, the first step of 60 requests per second was the warm-up after a restart. It had 5.6% of its requests over the limits, but all higher rates passed. The 12:50 test probably failed for the same reason, because 140 passed after a warm-up.

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — All services | Prepare the answers before clients ask for them. | PF1, PF2. Related: NFR2, NFR7, NFR9 and the queries of all services. | CQRS, Polyglot persistence, prepared query data, events with local copies |

### Iteration 1

#### All services

The goal is to reduce the work of each read. The queries that calculate results over many lendings come first because they are the slowest in the monolith. The table shows the slowest operations at 140 requests per second. Most other operations have a median below 20 ms.

| Operation | Service | Median |
|---|---|---|
| Top 5 books | Books | 104 ms |
| Top 5 authors | Authors | 84 ms |
| Lendings per month | Genres | 68 ms |
| Registration of a reader | Readers | 62 ms |
| Login | Users/Auth | 59 ms |
| Average lending duration per month | Genres | 59 ms |
| Creation of a user | Users/Auth | 55 ms |
| Top 5 readers | Readers | 28 ms |

The login, the registration of a reader and the creation of a user are slow because the password must be protected. This work cannot be prepared before the request.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### All services

- **Details and searches:** the most frequent reads of all services.
- **Lists that combine services:** such as the books of an author or the lendings of a reader.
- **Top 5:** needs data from Books and Lending.
- **Changes:** must not become slower.
- **Login:** is frequent and uses a lot of CPU.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### All services

Question: how should each service answer its queries?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — Calculate each answer from normalized tables | The query joins the tables that it needs. | Data is stored once. | The reports stay slow and use more CPU as lendings grow. |
| B — Keep answers in a temporary cache | The first request calculates the answer and the next ones reuse it. | It is simple to add. | Some requests stay slow, and old answers must be removed. |
| C — Prepare the answers when events arrive | Each document holds the answer to a query. | All reads are simple and use little CPU. | Data is stored more than once and may be a few seconds old. |

### Selected alternative

#### All services

Alternative C was selected. It removes the calculation from every read and works with the separate query instance. An age of up to 5 seconds is accepted by NFR9.

#### Selected tactics

##### All services

| Tactic | Use in each service | Drivers |
|---|---|---|
| Reduce computational overhead | Answers are prepared once for each event and not for each request. | PF1, PF2 |
| Maintain multiple copies of data | The query database has its own copy, organized for reads. | PF1, PF2 |
| Introduce concurrency | Reads and changes are handled by different instances. | PF1 |
| Maintain multiple copies of computations | A second query instance shares the reads during a peak. | PF1 |

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### All services

| ID | Design decision | Rationale |
|---|---|---|
| MS-02 | Reads and changes will use different instances. | Changes do not slow down reads. |
| MS-03 | PostgreSQL will store changes and MongoDB will store query data. | Each database suits the work of its side. |
| MS-06 | The answers that combine data or need calculations will be prepared when events arrive. | The slowest queries become simple reads. |
| MS-09 | A second query instance will be available for peaks. | More requests can be answered in high demand. |

### Constraints

#### All services

| ID | Constraint | Origin |
|---|---|---|
| CON-PF-1 | A query does not call another service. | PF1, AV2 |
| CON-PF-2 | A change appears in all queries within 5 seconds. | NFR9 |
| CON-PF-3 | Lists that can grow without limit are returned in pages when the API of the monolith allows it or a requirement asks for it. | NFR4, PF2 |
| CON-PF-4 | The comparison with the monolith uses the same data, request mix, warm-up and total of 2 CPUs. | PF1, PF2 |

### Responsibility assignment rationale

#### All services

| Element | Responsibility | Related drivers |
|---|---|---|
| Query instance | Answer reads from prepared documents. | PF1, PF2 |
| Event receiver of the query instance | Update the prepared documents. | PF1, NFR9 |
| Command instance | Save changes without waiting for the broker or the query data. | PF2 |

### Connection of elements — Interface contracts

#### All services

| Boundary | Input | Output / obligation |
|---|---|---|
| Reads | A `GET` request | The answer is read from MongoDB without calculations over all lendings. |
| Events | An event from the service itself or from another service | The affected documents are updated. |

Each service will prepare the answers of its own queries.

| Service | Answers prepared when events arrive |
|---|---|
| Authors | Books and co-authors of an author, Top 5 authors |
| Books | Searches by genre and author, Top 5 books, suggestions, average lending duration |
| Genres | Top 5 genres, average lendings, lendings per month, average lending duration |
| Readers | Lendings of a reader, Top 5 readers, overall and per genre |
| Lending | Lending searches, overdue lendings, average lending duration |
| Users/Auth | None. Its queries are simple reads. |

Lists that depend on the date, such as overdue lendings and the results of the last year, will also be updated when the day changes.

The complete comparison will use these limits. All containers of the microservices will share the same 2 CPUs.

| Resource | Monolith | Microservices |
|---|---|---|
| CPU | 2 | 2 in total |
| Memory | 1 GB | Up to 10 GB in total |

The memory is different because each instance is a separate Java process. It will be recorded as a cost of the new architecture. The 10 GB is an estimate and will be corrected after the services are measured.

| Part | Memory limit |
|---|---|
| 12 instances of the 6 services | 512 MB each |
| PostgreSQL server | 1 GB |
| MongoDB server | 1 GB |
| RabbitMQ | 512 MB |
| Gateway | 128 MB |
| Extra query instance during a peak | 512 MB |

### Technical Memos

- [Authors microservice](Technical%20Memos/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
|  | PF1: the design reduces the work of each read, but the target depends on all services and must be measured. |  |
|  | PF2: the slowest query is improved, but each operation must be compared with the monolith. |  |

### Analysis — Iteration 1

#### All services

- **Goal:** the design removes the most expensive calculations from the reads.
- **Trade-off:** reads are faster, but data is stored more than once and may be up to 5 seconds old.
- **Risk:** all processes share 2 CPUs. The broker, the databases and the 12 instances may use the CPU time that was saved.
- **Risk:** a request that is already fast in the monolith may become slower because it also passes through the gateway.
- **Verification:** the checks in the technical memo of each service will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### All services

- Confirm the 150 requests per second, the request mix and the hardware limits with the group and the PO.
- Measure the memory of the services and correct the limits.

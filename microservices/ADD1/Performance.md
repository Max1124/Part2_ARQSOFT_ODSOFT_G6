# ADD1 — Iteration 2: Performance

**In short:** half of the time of the monolith goes to three operations: login, Top 5 books and Top 5 authors. The Top 5 is no longer calculated in every request, login is isolated from the reads, and no service waits for another one while it blocks its own changes. No operation can be slower than in the monolith.

Requirements and scenarios: [ADD1.md](ADD1.md).

## Step 1 — Review inputs

Drivers: QAS1 (high demand), QAS2 (slow service) and QAS10 (comparison with the monolith). Requirements: NFR-2, from 150 to 188 requests per second, and NFR-9, no operation below the monolith.

**Bottlenecks** of the monolith and of the current microservices:

| Bottleneck | Service | Evidence |
|---|---|---|
| Login uses 25% of the response time with 4% of the requests. | Users/Auth | [k6 measurement](ADD1.md#baseline--what-was-measured) |
| Top 5 books and Top 5 authors use 24% with 3% of the requests. | Books, Authors | The same |
| All changes stop while one of them waits for another service, up to 10 seconds for each wait. | Books, Readers | `DomainWriteAspect` takes the lock before the remote request |
| Lists need extra queries. | Books | `Book.authors` is lazy |
| Every request now also passes through the gateway, which opens a new connection to the service each time. | All | `microservices/nginx.conf` has no connections kept open |

## Step 2 — Goal

Do less work in each read, stop slow operations from delaying the others, and keep the extra steps of the microservices as short as possible.

## Step 3 — Elements to decompose

The Q of Books, Authors, Genres and Readers, which have the reports, and the C of Books, Readers and Users/Auth.

## Step 4 — Design concepts

### Alternatives

C and Q already separate reads from changes (DEC-02). The question is: how does Q answer the Top 5 and the reports quickly?

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| R1 — Calculate in every request | Always correct. No code. | It is the main cost today. |
| R2 — Keep the result for a short time | Very little code. One calculation serves many requests. | The result can be 60 seconds old. |
| R3 — Prepare the result when each event arrives | Every read is simple | Code for each report, and work for each event |

### Selected alternative — R2

A Top 5 of the last year does not change much in 60 seconds. R2 removes almost all the calculations with much less code than R3, and the time until the submission is short.

### Selected tactics

- **Introduce Concurrency:** reads, changes and login run in different processes (QAS1).
- **Maintain Multiple Copies of Computations:** results of reports are kept (QAS1).
- **Reduce Computational Overhead:** fewer queries, no remote wait inside the lock, and connections that are used again (QAS1, QAS2, QAS10).

Pattern: CQRS.

## Step 5 — Elements and responsibilities

| ID | Design decision | Rationale | State |
|---|---|---|---|
| PERF-01 | Login runs in UsersC, separate from all reads. | Its CPU cost protects the passwords and cannot be removed, so it is isolated (QAS1). | Missing |
| PERF-02 | BooksC and ReadersC ask the other service **before** they take the write lock. | A slow service delays only one request (QAS2). | Missing |
| PERF-03 | Q keeps the Top 5 and the reports for 60 seconds *(proposed)*, and lists use fewer queries. | Removes the most expensive calculations (QAS1). | Missing |
| PERF-04 | The gateway keeps its connections open. A read never waits for another service or for RabbitMQ. | The extra step costs as little as possible (QAS10). | Partial: reads already use local copies |

| Service | What changes |
|---|---|
| Books | Top 5, lists with authors, suggestions. Genre reserved before the lock. |
| Authors | Top 5 |
| Genres | Reports of lendings |
| Readers | Top 5. Account and genres requested before the lock. |
| Lending | Nothing more than C and Q |
| Users/Auth | Login isolated in C |

### Technical memo

[Expensive operations and remote waits](Technical%20Memos/Performance/ReadsAndRemoteWaits.md): the steps to register a book or a reader without blocking the others, and what is not decided yet about NFR-9.

## Step 6 — Views

![Remote waits and the write lock](Images/Perf-RemoteWait.png)

Red: the lock is held during the remote waits. Green: the lock is held only for local work.

## Step 7 — Analysis

| Partially addressed | Addressed in the design |
|---|---|
| QAS1: the gain depends on E1 | QAS2 |
| QAS10: the design helps, but each operation must be measured | |

- **Trade-off:** faster reads, but they can be some seconds old, and reports 60 seconds.
- **Risk:** 12 processes, the databases and the broker share the same 2 CPUs. They can use the time that was saved.
- **Risk (QAS10):** the operations below are the ones that can become slower than in the monolith. They are the first to compare.

| Operation | Why it can be slower | What the design does |
|---|---|---|
| Simple reads, 3 to 5 ms today | They also pass through the gateway | PERF-04, and fewer queries in PERF-03 |
| Registration of a reader, about 60 ms | It waits for UsersC and GenresC | PERF-02 makes the waits shorter for the others, but this request still waits |
| Registration of a book, 4 to 11 ms | It waits for GenresC | The same |
| Login, about 60 ms | The password check has a fixed cost, and there is the gateway | PERF-01 isolates it |

- **Verification:** E1 and E2, comparing operation by operation. Only the monolith was measured, so NFR-9 is **not proved yet**.

## Step 8 — Next

Continue with [Scalability](Scalability.md).

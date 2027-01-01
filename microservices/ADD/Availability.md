# ADD — Iteration 5: Availability

**In short:** C and Q of a service fail separately. When Q stops, C answers the reads. When C stops, reads continue. When a service stops, the others continue with their local copies. When a process changes several services, an orchestrator finishes it or undoes it.

Requirements and scenarios: [ADD.md](ADD.md).

## Step 1 — Review inputs

Drivers: QAS5 (something stops), QAS6 (a process fails) and QAS7 (update). Requirements: NFR-1, NFR-7, NFR-8, P2-FR1, P2-FR2 and P2-FR3.

- In the monolith, a failure stops everything.
- In the current microservices, it stops one service completely, because reads and changes are in the same process.
- One database transaction can no longer change books, readers and loans together.

## Step 2 — Goal

Keep reading when something stops, recover without help, and never leave a process half done.

## Step 3 — Elements to decompose

All application services, the gateway, and the three processes of Project 2.

## Step 4 — Design concepts

### Alternatives

Question 1: how is a process that changes several services coordinated?

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| T1 — One transaction across the services | Immediate consistency | Blocks all of them. Not simple with H2 and RabbitMQ. |
| T2 — Saga without an orchestrator | No central element | The rule is divided between services, and the state is hard to know. |
| T3 — Saga with the orchestrator in the service that receives the request | One place knows the state and the rule | That service has two responsibilities |

Question 2: how is a service updated?

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| U1 — Two complete versions (blue/green) | Fast change | Twice the hardware |
| U2 — The new instance starts before the old one stops | Only one more instance | Two versions work together for some time |

### Selected alternatives — T3 and U2

T3 follows the class guidance and needs no new service. U2 uses less hardware.

### Selected tactics

- **Redundancy of the reads:** Q, and C when Q stops (QAS5).
- **Restart:** Swarm replaces an instance that stops (QAS5).
- **Health check and Removal from Service:** only ready instances receive requests (QAS5, QAS7).
- **Graceful Degradation:** reads continue with local copies (QAS5).
- **Retry:** saved events are sent again when the broker returns (QAS5).
- **Rollback:** undo the steps of a saga (QAS6), or return to the previous version (QAS7).

## Step 5 — Elements and responsibilities

### Design decisions

| ID | Design decision | Rationale | State |
|---|---|---|---|
| AVAI-01 | C and Q run in different processes and receive requests only when ready. If Q stops, the gateway sends the reads to C. | One failure does not stop the reads (QAS5). | Exists |
| AVAI-02 | Docker Swarm replaces failed instances, starts the new version before it stops the old one, and returns to the previous version if the new one is unhealthy. | Updates without downtime (QAS7). | Missing |
| AVAI-03 | Services use local copies and save their events. A request that needs a stopped service receives `503` quickly. | A failure stays in one service (QAS5). | Partial: the wait is still 10 seconds |
| AVAI-04 | Each process is a saga. The service that receives the request orchestrates it and saves its state. | No partial changes (QAS6). | Exists |
| AVAI-05 | Books has the number of copies of each book. LendingC refuses a loan when all the available copies are lent. | A lost copy becomes unavailable for lending (P2-FR3). | Missing |

### Failure propagation — what happens when something stops

| Stopped | Continues | Refused |
|---|---|---|
| **Q** of a service | Everything. C answers the reads. | — |
| **C** of a service | Reads of that service, and the other services | Changes of that service, until C restarts. In Users/Auth, also login. |
| Users/Auth, C and Q | Everything for users with a token | Login and new readers |
| Authors | Books and searches by author name | Requests about authors |
| Genres | Other reads, loans, and changes that keep the genre | New books, and readers with interests |
| Readers | Loans of known readers | Requests about readers |
| Lending | Catalogue and readers | Loans and returns |
| RabbitMQ | Reads, and changes inside one service | Requests that need another service |

### The three processes

| | P2-FR1 — Consolidate a genre | P2-FR2 — Close a membership | P2-FR3 — Report a lost copy |
|---|---|---|---|
| Orchestrator | GenresC | ReadersC | LendingC |
| Steps | Books changes A to B, then Readers | Lending checks and blocks, then Users/Auth disables | Books marks the copy, Readers blocks the reader, then the loan is closed |
| If it fails | Books and interests return to A | Unblock and enable | Remove the mark and the block. The loan stays active. |

The answer is `200` when it is completed, `202` when it is still running, and `409` when it was refused or undone.

### Technical memos

- [Instances, failures and updates](Technical%20Memos/Availability/InstancesAndFailures.md): the health checks, the update of a version, and why there are not two C and two Q (AVAI-01 to AVAI-03).
- [Processes that change several services](Technical%20Memos/Availability/MultiServiceProcesses.md): the three new features, step by step, and how each one is undone (AVAI-04 and AVAI-05).
- [Report a lost copy](Technical%20Memos/Availability/LostCopySaga.md): P2-FR3 in detail.

## Step 6 — Views

### Close a membership

![Close a membership](Images/Avai-CloseMembership.png)

Lending comes first because it is the one that can refuse.

### Consolidate a genre

![Consolidate a genre](Images/Avai-ConsolidateGenre.png)

### Update of a service

![Update of a service](Images/Avai-UpdateAndRollback.png)

## Step 7 — Analysis

| Partially addressed | Addressed in the design |
|---|---|
| Automatic return to the previous version works only during the update | QAS5, QAS6, QAS7 |
| P2-FR3: the copy is not unavailable yet (AVAI-05) | |

- **Trade-off:** continuity and consistency, but more processes to run and sagas to test.
- **Limit:** there is one C for each service, so changes stop until it restarts, within 60 seconds. If NFR-7 needs two of each role, SCAL-01 allows it, but the processes change from 12 to 24.
- **Risk:** the gateway, RabbitMQ, each database and the machine are still single points of failure.
- **Verification:** E4 and E5 were run on 2027-01-01 ([evidence](Evidence/Failures/README.md)). E6 has no results yet.

### Results of E4 and E5

| Stopped for 60 seconds | Reads answered | Changes | Confirmed changes lost |
|---|---|---|---|
| BooksQ | 99.93% | All accepted | 0 |
| BooksC | 100% | Books refused them. Accepted 9 seconds after the start command. | 0 |
| BooksC and BooksQ | 89.78%. Only the reads of Books failed. | Books refused them. Accepted 16 seconds after the start command. | 0 |
| RabbitMQ | 100% | All accepted | 0 |

- **Cause:** C and Q fail separately (AVAI-01), and each service has local copies and saves its events (AVAI-03).
- **Decision:** C and Q stay in different processes. In the monolith, one restart failed 6.3% of the reads of everything.
- **Processes:** P2-FR1 and P2-FR2 were undone when a participant stopped, also with a restart of the orchestrator. In P2-FR3 this was not tested with the real processes.
- **Limits:** one run, few requests, without Docker, and only Books was stopped.

## Step 8 — Next

Make a lost copy unavailable for lending (AVAI-05). Continue with [Configurability](Configurability.md).

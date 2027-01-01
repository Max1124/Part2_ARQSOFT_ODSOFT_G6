# ADD — From the monolith to microservices

This file details the ADD process used to transform the Project 1 monolith into microservices. It follows the same logic as the [Project 1 ADD](../../Docs/DocsMasterDegree/system-to-be/ADD.md), Steps 1–8.

It is the ADD of the group. It replaced a first version, which is compared [below](#differences-from-the-first-version). Values marked *proposed* wait for the PO. The monolith was measured on 2026-12-30. In the microservices, [failures were tested](Evidence/Failures/README.md) on 2027-01-01. Performance was not measured yet.

## Design iterations

| Iteration | Question | Main decision |
|---|---|---|
| 1 — [Decomposition](Decomposition.md) | Which entities become microservices? | Six services, each one divided into Command (C) and Query (Q). |
| 2 — [Performance](Performance.md) | How can the LMS answer more requests in a peak? | Reads do not compete with changes and login. The Top 5 is not calculated in every request. |
| 3 — [Scalability](Scalability.md) | How can several instances work together? | C has the original data, and each Q has its own copy. |
| 4 — [Elasticity](Elasticity.md) | How can capacity follow demand? | A controller adds and removes Q instances. |
| 5 — [Availability](Availability.md) | How can the LMS continue when something fails? | C and Q fail separately, and processes use sagas with an orchestrator. |
| 6 — [Configurability](Configurability.md) | How can this be adjusted without changing code? | Settings outside the image, each one with one owner. |

The first iteration is about **entities**. The others are about the **whole system**, and say what changes in each service. The order matters: elasticity needs scalability, and scalability needs C and Q.

## Starting point

ADD starts from the **Project 1 monolith** (`70003e6`), as accepted by the teacher. It has the functionality that must be preserved: books, loans, policies, notifications and bibliographic sources. It is also the as-is. The [baseline](#baseline--what-was-measured) was measured with the current code running as a monolith.

The teacher's `lms-books` example was used as a reference for publishers, receivers and queues in RabbitMQ.

## Requirements

### Non-functional requirements

| ID | Requirement | Source |
|---|---|---|
| NFR-1 | Improve availability. | P2, C2 |
| NFR-2 | Increase performance by 25% in high demand (more than **150 requests per second**). | P2, C2 |
| NFR-3 | Use hardware parsimoniously. Peaks above 150 requests per second occur seldom. | P2, C2 |
| NFR-4 | Clients are not affected by API changes. | P2, C2 |
| NFR-5 | Follow API-led connectivity. | P2, C2 |
| NFR-6 | Preserve existing functionality and configurability. | P2 |
| NFR-7 | At least two instances of each service in production and in staging. | ODSOFT |
| NFR-8 | Update each service alone, without downtime, and return to the previous version if it is unhealthy. | ODSOFT |
| NFR-9 | Performance is never below the monolith, in any operation. | Group |

### New functional requirements

| ID | Requirement | Services | State |
|---|---|---|---|
| P2-FR1 | As a librarian, consolidate a redundant genre into another existing genre with a single request, so that the **classification of the books and the interests of the readers remain consistent**. | Genres, Books, Readers | Implemented |
| P2-FR2 | As a librarian, close a reader's membership and disable the user account with a single request. It must verify that there are **no active loans**, and **preserve the loan history**. | Readers, Lending, Users/Auth | Implemented |
| P2-FR3 | As a librarian, report the loss of a book copy with an active loan, with a single request. It must close the loan **with a recorded loss**, mark the copy as **lost and unavailable for lending**, **block the reader** from new loans, and preserve the relation between reader, loan and book. | Lending, Books, Readers | Partial: the copy is marked as lost, but the book can still be lent |

All Project 1 functionality is preserved, with the same URLs.

### Constraints

Class guidance:

- Each microservice is divided into **Command** (`POST`, `PUT`, `PATCH`, `DELETE`) and **Query** (`GET`), for example AuthorsC and AuthorsQ.
- RabbitMQ between services, with publishers and receivers.
- H2 as database.
- Sagas with an orchestrator.
- Notifications in Lending.

Everything runs on one machine.

## Baseline — what was measured

The monolith was measured with k6 on 2026-12-30, with 2 CPUs and 1 GB of memory. The test ran 3 times, each one after a restart and a warm-up ([summary](../../performance/results/as-is-summary.md), [test guide](../../performance/README.md)).

The measured code is commit `5963b8f` running as one process. The events and the saga of the microservices are off in this mode.

### Performance

95th percentile of the response time, in milliseconds:

| Requests per second | [Run 1](../../performance/results/all-202612302115.md) | [Run 2](../../performance/results/all-202612302138.md) | [Run 3](../../performance/results/all-202612302202.md) | Median | Within limits |
|---|---|---|---|---|---|
| 60 | 67 | 65 | 67 | **67** | 3 of 3 |
| 140 | 69 | 85 | 116 | **85** | 3 of 3 |
| 150 | 81 | 110 | 649 | **110** | 3 of 3 |
| 160 | 1167 | 1641 | 2484 | **1641** | 2 of 3 |

A step is within the limits when at most 5% of the requests are slow (more than 2 seconds), fail or are not sent.

- **Y = 150 requests per second**, the highest rate that passed in all runs. The goal, 25% more, is **188**.
- At 160 the monolith is at its limit: the median goes from 110 to 1641 ms.

Where the time goes, at 60 requests per second:

| Operation | Requests | Response time |
|---|---|---|
| Login | 4% | **27%** |
| Top 5 books and Top 5 authors | 3% | **23%** |
| All the others | 93% | 50% |

The last column is an estimate: median time × number of requests, average of the 3 runs.

**Reading:** the monolith is not slow in simple searches, which take 3 to 5 ms. Three operations use half of the time. The design attacks them first.

### Restart and resources

| Measure | Result |
|---|---|
| Reads that failed in one restart, with 10 per second | 113 of 1801, about **11 seconds** without answers |
| Time until the monolith was ready again | 16 seconds |
| Memory without requests, after the start | 306 MiB |
| Memory after the load | 793 MiB. It is not returned after the peak. |
| CPU without requests | 0.3% to 3% |

**Limits of the measurement:** k6 ran on the same computer. The results became worse from run 1 to run 3, and the cause is not known. At 150 the 95th percentile changes a lot between runs, so the comparison of each operation is more reliable at 60 and 140.

## Quality Attribute Scenarios

The numbers are used only in ADD.

### Performance

#### QAS1 – High demand

| Element | Statement |
|---|---|
| Stimulus | More than 150 requests per second, with the request mix of the k6 test. |
| Stimulus source | Readers and librarians. |
| Environment | High demand. |
| Artifact | All services, with the same 2 CPUs as the monolith. |
| Response | The requests are answered correctly. |
| Response measure | At least 188 requests per second. At most 5% of the requests take more than 2 seconds, fail or are not sent, as in the k6 test. |

#### QAS2 – Writing while another service is slow

| Element | Statement |
|---|---|
| Stimulus | Genres or Users/Auth takes 5 seconds to answer. |
| Stimulus source | The slow service. |
| Environment | Normal operation. |
| Artifact | BooksC and ReadersC. |
| Response | Only the request that needs the slow service is affected. It waits at most 2 seconds *(proposed)*, and is then refused with `503`. |
| Response measure | The p95 of the other writes grows less than 10% *(proposed)*. |

#### QAS10 – Comparison with the monolith

| Element | Statement |
|---|---|
| Stimulus | Users read and change data. |
| Stimulus source | Readers, librarians and administrators. |
| Environment | Any demand that the monolith supports, up to 150 requests per second. |
| Artifact | All services, with the same 2 CPUs as the monolith. |
| Response | Each operation is answered at least as well as in the monolith. |
| Response measure | For each operation, throughput is not lower and the 95th percentile is not higher than in the monolith. P2-FR1 to P2-FR3 are not compared, because the monolith does not have them. |

### Scalability

#### QAS3 – Adding an instance

| Element | Statement |
|---|---|
| Stimulus | One more instance of C or Q of a service is started. |
| Stimulus source | Administrator or scaling controller. |
| Environment | Normal operation or high demand. |
| Artifact | Any of the six services. |
| Response | All instances receive requests and work with the same data. |
| Response measure | 0 lines of code changed. 0 repeated loan numbers or notifications. Copies are equal within 5 seconds *(proposed)*. |

### Elasticity

#### QAS4 – Demand rises and falls

| Element | Statement |
|---|---|
| Stimulus | Demand goes above the upper limit, and later below the lower limit. |
| Stimulus source | Readers and librarians. |
| Environment | Minimum capacity in use. |
| Artifact | Scaling controller and Q instances. |
| Response | A Q instance is added, and removed when it is no longer needed. |
| Response measure | Ready within 90 seconds. Back to the minimum within 10 minutes. 0 requests lost by the reduction *(proposed)*. The CPU and memory of the extra instance, and of the infrastructure, are recorded. |

### Availability

#### QAS5 – An instance or a service stops

| Element | Statement |
|---|---|
| Stimulus | C or Q of a service stops, or a whole service or RabbitMQ stops for 2 minutes. |
| Stimulus source | Failure of the process. |
| Environment | Normal operation. |
| Artifact | The elements that continue. |
| Response | If Q stops, C answers the reads. If C stops, reads continue and changes wait for its restart. The other services continue. |
| Response measure | At least 99% of the reads succeed. Changes are accepted again within 60 seconds. Refused requests answer within 3 seconds *(proposed)*. 0 confirmed changes lost. |

#### QAS6 – A process that changes several services fails

| Element | Statement |
|---|---|
| Stimulus | A participant refuses its step or does not answer. |
| Stimulus source | Failure, or a rule such as an active loan. |
| Environment | P2-FR1, P2-FR2 or P2-FR3 is running. |
| Artifact | Orchestrator and participants. |
| Response | The steps already done are undone, and the librarian receives the reason. |
| Response measure | No service stays in a partial state, also after a restart. |

#### QAS7 – A service is updated

| Element | Statement |
|---|---|
| Stimulus | A new version of one service is deployed. |
| Stimulus source | Administrator or pipeline. |
| Environment | Normal operation. |
| Artifact | The updated service. |
| Response | The new instance starts before the old one stops. An unhealthy version returns to the previous one. |
| Response measure | At least 99% of the requests succeed *(proposed)*. No other service is deployed. |

### Configurability

#### QAS8 – Changing a setting

| Element | Statement |
|---|---|
| Stimulus | The number of instances, a time limit, or a Project 1 setting must change. |
| Stimulus source | Administrator. |
| Environment | Setup or deployment time. |
| Artifact | Settings of one service. |
| Response | The new value is read and checked at startup. |
| Response measure | 0 lines of code changed. Only the owner of the setting restarts. An invalid value stops the startup. |

### Compatibility

#### QAS9 – Changing an API or an event

| Element | Statement |
|---|---|
| Stimulus | A developer changes an API or an event of one service. |
| Stimulus source | Developer. |
| Environment | Development and CI. |
| Artifact | API and event contracts. |
| Response | The provider is checked against what its consumers use. |
| Response measure | An incompatible change fails the build. |

## Prioritization

| Scenario | Importance | Risk / Difficulty | Priority |
|---|---|---|---|
| QAS1, QAS3, QAS6, QAS10 | High | High | 1 |
| QAS5, QAS7 | High | Medium | 1 |
| QAS4 | High | High | 2 |
| QAS2 | Medium | Low | 2 |
| QAS9 | High | Medium | 2 |
| QAS8 | Medium | Low | 3 |

QAS4 is after QAS3 because it depends on it.

## As-is view

![N2 physical view as-is](Images/AsIs-N2-Physical.png)

One JAR and one database file. A peak in searches needs a copy of everything, a failure stops everything, and a change needs a deployment of everything.

The six services already exist in a first version (`865434a`), with one instance of each and without the division into C and Q. The division was added on 2026-12-31.

## To-be views

### N2 — Logical view

![N2 logical view to-be](Images/ToBe-N2-Logical.png)

### N2 — Physical view and mapping

![N2 physical view to-be](Images/ToBe-N2-Physical.png)

| Service | Code | Command | Query |
|---|---|---|---|
| Books | `bookmanagement`, `bibliographicmanagement` | BooksC | BooksQ |
| Authors | `authormanagement` | AuthorsC | AuthorsQ |
| Genres | `genremanagement` | GenresC | GenresQ |
| Readers | `readermanagement` | ReadersC | ReadersQ |
| Lending | `lendingmanagement`, `notificationmanagement` | LendingC | LendingQ |
| Users/Auth | `usermanagement`, `auth` | UsersC, with the login | UsersQ |

C and Q of a service are the **same image**, with a different setting. Each C has one persistent H2 server. Each Q has its own temporary H2.

**Cost:** 12 Java processes in normal operation, against one in the monolith. They must share the same 2 CPUs in the comparison. Memory is also a cost: the monolith uses 306 MiB without requests, so 12 processes probably do not fit in 1 GB. The comparison uses the same CPU and records the memory. More processes do not create more CPU, so the gain must come from doing less work (Top 5, lists) and from waiting less (lock).

## Traceability

| Requirement | Scenario | Decisions | State of the code |
|---|---|---|---|
| NFR-4, NFR-5 | QAS9 | DEC-01 to DEC-05 | Services, gateway, C and Q exist. Contract tests exist only for P2-FR3. |
| NFR-2, NFR-9 | QAS1, QAS2, QAS10 | PERF-01 to PERF-04 | Partial: only the login is isolated |
| NFR-2, NFR-7 | QAS3 | SCAL-01 to SCAL-03 | Partial: each Q has its copy |
| NFR-3 | QAS4 | ELAS-01, ELAS-02 | Missing |
| NFR-1, NFR-7 | QAS5 | DEC-02, AVAI-01, AVAI-03 | C and Q, local copies and outbox exist, and were tested (E4). The shorter wait (AVAI-03) is missing. |
| NFR-8 | QAS7 | AVAI-02, CFG-03 | Missing |
| P2-FR1 | QAS6 | AVAI-04 | Exists |
| P2-FR2 | QAS6 | AVAI-04 | Exists |
| P2-FR3 | QAS6 | AVAI-04, AVAI-05 | Partial. The copy does not become unavailable. |
| NFR-6 | QAS8 | CFG-01, CFG-02 | Partial |

## Evaluation plan

C1 asks for a baseline, a changed version and representative evidence. Same machine, 2 CPUs in total, same data and requests, at least 3 times each.

| Experiment | What is done | Scenario |
|---|---|---|
| E1 — Load | The k6 test of the group, with 60, 140, 150, 160, 170 and 188 requests per second after a warm-up, in the monolith and in the microservices. The operations are compared one by one. | QAS1, QAS3, QAS10 |
| E2 — Slow service | Delay Genres and Users/Auth by 5 seconds | QAS2 |
| E3 — Rise and fall | Normal demand, peak, normal demand. Measure also the fixed cost of the infrastructure, without demand. | QAS4 |
| E4 — Failures (**done**, [results](Evidence/Failures/README.md)) | Stop a Q, a C, a whole service, and RabbitMQ | QAS5 |
| E5 — Processes (**done** in P2-FR1 and P2-FR2, [results](Evidence/Failures/README.md#e5--processes-that-change-several-services)) | Fail a step of each process, repeat a message, restart the orchestrator | QAS6 |
| E6 — Update | Deploy a good version and an unhealthy one | QAS7 |
| E7 — Contract | Remove a field that a consumer uses | QAS9 |

For each experiment, the analysis must say what was observed, the architectural cause, the limits of the test, and if a decision changes. A result below the goal is accepted by C1 if it is measured and explained.

## Implementation order

1. Repeat the baseline 3 times (E1). **Done.**
2. The role setting and the gateway routing. The services share the code, so this gives C and Q to all six. **Done.**
3. The event queue of each Q (**done**), and the H2 server of each C.
4. P2-FR1 (**done**), P2-FR2 (**done**), and the missing part of P2-FR3 (AVAI-05).
5. PERF-02 to PERF-04: Top 5, lists, remote waits and gateway connections.
6. Docker Swarm, updates and the controller.
7. Contract tests, and the experiments.

## Differences from the first version

The group had a first version of the ADD (in the history of the repository, until commit `9eccd9a`). These are the differences and the reasons for the choice:

| Subject | First version | This ADD | Reason |
|---|---|---|---|
| C and Q in all services | Yes | Yes | — |
| No operation slower than the monolith | Required | Required | — |
| Database | PostgreSQL and MongoDB | H2 | Class guidance, and the code already works with it |
| Sagas | Choreography | Orchestrator | Class guidance |
| Login | In the query instance | In the command instance | It is a `POST`, and passwords do not need to be copied |
| Scaling | By hand | Automatic controller | NFR-3 asks for hardware according to demand |
| Top 5 and reports | Prepared when each event arrives | Kept for a short time | Less code. E1 must show if it is enough |

## Questions for the PO

| Question | Assumption |
|---|---|
| Is Polyglot Persistence mandatory? If it is, is MongoDB in the Q of one service enough? | H2 is implemented first in all services. If it is mandatory, AuthorsQ changes to MongoDB. |
| How many copies does a book have? | One number for each book, given by the librarian (AVAI-05) |
| Are 150 requests per second and the request mix accepted? | Yes |
| Do one C and one Q count as the two instances of NFR-7, or does each role need two? | They count. The number is a setting, so it can change without code. |
| How old can a read be? | 5 seconds |
| Is a consolidated genre deleted? | Yes |
| May a process answer `202` and finish later? | Yes |
| Must a closed reader lose access immediately? | New loans are refused immediately. The token works until it expires. |

# ADD1 — Iteration 3: Scalability

**In short:** C has the original data and each Q has its own copy. To read more, we add a Q. Work that cannot be repeated is done by one instance at a time.

Requirements and scenarios: [ADD1.md](ADD1.md).

## Step 1 — Review inputs

Driver: QAS3 (adding an instance). Requirements: NFR-2 and NFR-7.

What would happen today with a second instance of a service:

| Problem | Service | Evidence |
|---|---|---|
| It could not open the database file. | All | `jdbc:h2:file:/data/...` |
| With another file, both would create the same loan and reader numbers. | Lending, Readers | The number is the count of the year plus one |
| Each reader would receive every notification twice. | Lending | Each process schedules the check |
| Each event would reach only one instance. | All | One queue for each service |

## Step 2 — Goal

Let several instances of C or Q work together, without conflicts or repeated work.

## Step 3 — Elements to decompose

Data, queues and scheduled work of each service.

## Step 4 — Design concepts

### Alternatives

Question: which database do C and Q use?

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| S1 — C and Q share one database | Always the same data | Reads and changes compete, and a failure stops both |
| S2 — Each instance has its own database, also each C | Any instance answers anything | Two C would create repeated numbers and conflicts |
| S3 — One database for the C of a service, and one copy for each Q | No conflicts. Reads scale and do not depend on C. | Changes do not scale. Reads can be some seconds old. |

### Selected alternative — S3

Most requests are reads, so it is enough that reads scale. It also works with H2, because each Q opens its own file.

### Selected tactics

- **Increase Resources (horizontal scaling):** more Q instances (QAS3).
- **Maintain Multiple Copies of Data:** one database for each Q (QAS3).
- **Use an Intermediary:** the gateway hides the number of instances from clients.

## Step 5 — Elements and responsibilities

| ID | Design decision | Rationale | State |
|---|---|---|---|
| SCAL-01 | The C of each service uses one H2 server, only for that service. | Two C can work at the same time, for example during an update. | Missing |
| SCAL-02 | Each Q instance has its own H2 and its own queue. It starts from a snapshot of C. | Every Q receives every event. | Exists, with one Q for each service |
| SCAL-03 | Only C has scheduled work, and one instance does it at a time. | A reader receives each notification once. | Partial: Q does not notify. The lock between two C is missing. |

| Part | Normal operation | Can grow |
|---|---|---|
| Q of each service | 1 | Yes, by adding copies |
| C of each service | 1 | A second one is possible, but changes still happen one at a time. It helps login, which only reads. |

### Technical memo

[Instances and data](Technical%20Memos/Scalability/InstancesAndData.md): how a new Q gets its data, and why H2 is enough.

## Step 6 — Views

![Instances and data](Images/Scal-WritersShareReadersCopy.png)

## Step 7 — Analysis

| Partially addressed | Addressed in the design |
|---|---|
| Changes do not scale | QAS3 |

- **Trade-off:** no conflicts, but the changes of a service depend on one database.
- **Risk:** the project does not use H2 in server mode yet. It is the first thing to test.
- **Risk:** more instances do not help when the 2 CPUs are full.
- **Verification:** E1, and create two loans at the same time in two LendingC. No results yet.

## Step 8 — Next

Agree on the database with the group. Continue with [Elasticity](Elasticity.md).

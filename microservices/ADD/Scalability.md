# ADD — Scalability

Requirements and scenarios: [ADD.md](ADD.md).
The decisions apply to all services: Authors, Books, Genres, Readers, Lending and Users/Auth. Each service will have a technical memo with its own details. The first one is the [Authors memo](Technical%20Memos/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### All services

It must be possible to increase the read capacity of any service without changing its code or scaling other services. The driver is SC1. The related requirements are NFR2, NFR3 and NFR8.

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — All services | Increase the read capacity by adding query instances. | SC1. Related: NFR2, NFR3, NFR8. | CQRS, instances without local state, load balancing |

### Iteration 1

#### All services

The goal is to add a second query instance that shares the reads. The command instance is not scaled because most requests are reads.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### All services

- **Query instance:** must not keep data that belongs to only one instance.
- **Query database:** is shared by all query instances.
- **Event queue:** must not deliver the same message to two instances.
- **Gateway route:** must share the reads between the instances.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### All services

Question: how should the read capacity of a service grow?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — A larger instance | The same instance receives more CPU and memory. | It needs no changes to the design. | It needs a restart, and one computer has a limit. |
| B — More complete instances of the service | Each new instance handles reads and changes. | There is only one type of instance. | It also adds resources to changes, which do not need them. |
| C — More query instances | Only the read side grows. | Resources go only where they are needed. | The query database is shared and can become the limit. |

### Selected alternative

#### All services

Alternative C was selected. Most requests are reads, so this uses the hardware where it has the most effect.

#### Selected tactics

##### All services

| Tactic | Use in each service | Drivers |
|---|---|---|
| Maintain multiple copies of computations | Two query instances answer the same reads. | SC1 |
| Use an intermediary | The gateway shares the reads and hides the number of instances. | SC1 |
| Increase resources | Each instance has its own CPU and memory limits. | SC1 |

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### All services

| ID | Design decision | Rationale |
|---|---|---|
| MS-02 | Reads and changes will use different instances. | Reads can grow alone. |
| MS-03 | All query instances will use the same MongoDB database of the service. Authors, Books and Readers will also share a photo volume between their own instances. | A new instance does not need to copy data. |
| MS-09 | All query instances will read from the same queue. | Each message is handled by one instance. |

### Constraints

#### All services

| ID | Constraint | Origin |
|---|---|---|
| CON-SC-1 | A query instance does not keep sessions or data in its own memory that other instances need. | SC1 |
| CON-SC-2 | Client URLs stay the same for any number of instances. | NFR4 |
| CON-SC-3 | An older event never replaces newer data, even when two instances receive events. | SC1 |

### Responsibility assignment rationale

#### All services

| Element | Responsibility | Related drivers |
|---|---|---|
| Gateway | Share the reads between the query instances. | SC1 |
| Query instance | Answer any read, independently of the instance that answered before. | SC1 |
| Query database | Serve all query instances of the service. | SC1 |

### Connection of elements — Interface contracts

#### All services

| Boundary | Input | Output / obligation |
|---|---|---|
| Gateway | A read request to the URL of the service | Any query instance can answer it. |
| Event queue | An event | One query instance updates the shared data. |

### Technical Memos

- [Authors microservice](Technical%20Memos/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
|  |  | SC1: a second query instance can share the reads without code changes. |

### Analysis — Iteration 1

#### All services

- **Goal:** the read capacity can grow without scaling the changes or other services.
- **Trade-off:** adding query instances is simple, but does not increase the capacity for changes.
- **Limit:** all query instances share one database.
- **Limit:** a photo volume belongs to one computer. Instances on different computers will need network storage.
- **Risk:** a second instance does not help if all CPUs of the computer are already in use.
- **Verification:** the checks in the technical memo of each service will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### All services

- Confirm the 50% growth of SC1 with tests.

# ADD — Elasticity

Requirements and scenarios: [ADD.md](ADD.md).
The decisions apply to all services: Authors, Books, Genres, Readers, Lending and Users/Auth. Each service will have a technical memo with its own details. The first one is the [Authors memo](Technical%20Memos/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### All services

Each service must be able to use more hardware during a peak and release it afterwards. The drivers are EL1 and EL2. The related requirements are NFR2, NFR3 and NFR8.

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — All services | Add a query instance during a peak and remove it afterwards. | EL1, EL2. Related: NFR2, NFR3, NFR8. | Scaling by hand, warm-up, load balancing, controlled shutdown |

### Iteration 1

#### All services

The goal is to follow the demand without failed requests. EL1 comes first because a slow reaction affects clients. EL2 completes the iteration by releasing the hardware.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### All services

- **Query instance:** must start quickly and stop without losing requests.
- **Gateway route:** must find new instances and stop using removed ones.
- **Demand information:** shows the Administrator when to act and which service needs the instance.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### All services

Question: how should the number of query instances follow the demand?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — Always run two query instances | The second instance is always ready. | There is no delay when a peak begins. | It uses hardware that is seldom needed. It does not respect NFR3. |
| B — Automatic scaling with Kubernetes | Instances are added and removed according to the measured load. | It does not depend on a person. | It needs new infrastructure and much more configuration. |
| C — Scaling by hand | The Administrator adds and removes the instance. | It is simple and works with Docker Compose. | It depends on the attention of the Administrator. |

### Selected alternative

#### All services

Alternative C was selected. Peaks seldom occur, so the simple solution is enough for now. Alternative B can be added later without changes to the services, because their query instances are already independent.

#### Selected tactics

##### All services

| Tactic | Use in each service | Drivers |
|---|---|---|
| Increase resources | A second query instance is added during a peak. | EL1 |
| Reduce resource usage | The second instance is removed after the peak. | EL2 |
| Monitor | The demand and response times are visible to the Administrator. | EL1, EL2 |

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### All services

| ID | Design decision | Rationale |
|---|---|---|
| MS-07 | A health check will show if an instance is ready. | The Administrator can confirm the result. |
| MS-09 | The Administrator will add and remove the second query instance by hand. A new instance will warm up before it accepts requests. | Hardware is used only when needed, and clients do not wait for a slow new instance. |

### Constraints

#### All services

| ID | Constraint | Origin |
|---|---|---|
| CON-EL-1 | One command instance and one query instance always stay in operation. | NFR8 |
| CON-EL-2 | A new instance does not accept requests before it is ready. | EL1 |
| CON-EL-3 | An instance finishes its requests before it stops. | EL2 |

### Responsibility assignment rationale

#### All services

| Element | Responsibility | Related drivers |
|---|---|---|
| Administrator | Decide when to add and remove an instance, and in which service. | EL1, EL2 |
| Query instance | Warm up before accepting requests. Finish its requests before stopping. | EL1, EL2 |
| Gateway | Find new instances and stop using removed ones. | EL1, EL2 |

### Connection of elements — Interface contracts

#### All services

| Boundary | Input | Output / obligation |
|---|---|---|
| Add an instance | A command from the Administrator | The new instance receives requests within 90 seconds. |
| Remove an instance | A command from the Administrator | The instance stops within 5 minutes and no request fails. |

### Technical Memos

- [Authors microservice](Technical%20Memos/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
|  | EL1: an instance can be added during a peak, but the reaction depends on the Administrator. |  |
|  | EL2: the instance can be removed without failed requests, but the decision depends on the Administrator. |  |

### Analysis — Iteration 1

#### All services

- **Goal:** the design uses extra hardware only during a peak and only in the service that needs it.
- **Trade-off:** scaling by hand is simple, but it is slower than automatic scaling.
- **Risk:** a peak may end before the Administrator reacts.
- **Risk:** starting a Java process uses CPU time when the demand is already high.
- **Verification:** the checks in the technical memo of each service will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### All services

- Write the guide that explains how to add and remove a query instance.
- Confirm with the PO that scaling by hand is enough.
- Decide how the Administrator will see the demand.

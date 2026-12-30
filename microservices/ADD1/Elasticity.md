# ADD1 — Iteration 4: Elasticity

**In short:** scalability is being *able* to have more instances. Elasticity is changing their number *when demand changes*. Only Q instances change, and BooksQ is the first one.

Requirements and scenarios: [ADD1.md](ADD1.md).

## Step 1 — Review inputs

Driver: QAS4 (demand rises and falls). Requirement: NFR-3.

Today capacity is fixed, and nothing measures demand.

## Step 2 — Goal

Have more capacity only while it is needed.

## Step 3 — Elements to decompose

The Q of each service. Its data is a copy, so it can start and stop safely. The controller starts with BooksQ, because Books has the largest share of the requests (35%). Another Q can be added to its settings.

## Step 4 — Design concepts

### Alternatives

Question: how does the number of Q instances change?

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| L1 — Always run the maximum | No delay | It is not parsimonious. |
| L2 — Change by hand | Simple | Depends on a person |
| L3 — Kubernetes with automatic scaling | Complete solution | More resources, and the group must learn it before the deadline |
| L4 — Docker Swarm with a small controller | Uses the same images, and also gives updates | The controller must be written |

### Selected alternative — L4

NFR-3 asks for hardware according to the demand at runtime. L4 does it with the least effort, and Swarm is also needed for the updates (AVAI-02). If there is no time for the controller, L2 uses the same instances.

### Selected tactics

- **Monitor:** read rate and CPU of the Q instances (QAS4).
- **Schedule Resources According to Demand:** the controller changes the number of instances (QAS4).
- **Bound the Use of Resources:** a minimum and a maximum (NFR-3).

## Step 5 — Elements and responsibilities

| ID | Design decision | Rationale | State |
|---|---|---|---|
| ELAS-01 | A controller keeps BooksQ between 1 and 2 instances. It adds quickly and removes slowly. | Follows demand without going up and down all the time. | Missing |
| ELAS-02 | A Q receives requests only when it is ready, and finishes them before it stops. | No request is lost by the change. | Missing |

| Action | Condition *(proposed)* |
|---|---|
| Add one | Above 70% of the capacity of a Q for 30 seconds |
| Remove one | Below 30% for 5 minutes |

### Technical memo

[Capacity by demand](Technical%20Memos/Elasticity/CapacityByDemand.md): which signals the controller uses, and what happens if it stops.

## Step 6 — Views

![Capacity follows demand](Images/Elas-RiseAndFall.png)

## Step 7 — Analysis

| Partially addressed | Addressed in the design |
|---|---|
| Limits of the controller: they depend on E1 | QAS4 |

- **Trade-off:** less hardware, but the start of a peak is served by the minimum capacity.
- **Limit:** on one machine, the new instance shares the same CPUs. It helps only if there is CPU available.
- **Infrastructure overhead:** elasticity also has a fixed cost, paid when there is no peak.

| Cost | When |
|---|---|
| Gateway, RabbitMQ, controller and one H2 server for each service | Always |
| One more Java process, and the snapshot that BooksC must create for it | Only in a peak |

If the fixed cost is higher than what the second instance saves, the monolith uses less hardware in normal demand. E3 must measure both.

- **Verification:** E3. No results yet.

## Step 8 — Next

Set the capacity of a Q with E1. Continue with [Availability](Availability.md).

# ADD — Configurability

Requirements and scenarios: [ADD.md](ADD.md).
Extensibility design this document builds on: [Extensibility.md](Extensibility.md).
Organization follows the faculty material *Something about Attribute-Driven Design 0.9*, Steps 1–8.
Detailed rationale is recorded in the [technical memo](Technical%20Memos/Configurability/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### Authors

The Administrator must be able to change the databases, broker, messaging behaviour and number of instances of Authors without changing the source code. The drivers are QAS5, QAS6 and QAS7. The related requirements are X-FR1 to X-FR3 and the non-functional requirements for availability, performance and hardware use.

### Variation and configuration points

#### Authors

| Configuration point | When it can change |
|---|---|
| Addresses and credentials of the databases | Startup |
| Address and credentials of the broker | Startup |
| Timeouts, prefetch, retries and outbox interval | Startup |
| Number of instances | Deployment |
| Destination of `/api/authors` in the gateway | Deployment |

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — Authors | Allow Authors to be configured and scaled without code changes. | QAS5, QAS6, QAS7. Related: X-FR1 to X-FR3 and the NFRs for availability, performance and hardware use. | Environment variables, profiles, startup validation, several instances with shared data |

### Iteration 1

#### Authors

The goal is to keep all settings outside the code and allow several instances to work together. QAS6 comes first because QAS5 needs a database server that all instances can share. QAS7 completes the iteration.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### Authors

- **Settings:** read and checked when Authors starts.
- **Database connections:** one for the command side and one for the query side.
- **Broker connection:** used to publish and receive events.
- **Outbox publisher:** must work correctly with several instances.
- **Photo storage:** must be shared by all instances.
- **Gateway route:** distributes requests between the instances.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### Authors

Question: where should the Authors settings be kept?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — Settings in the code | Values are written in the source code. | It is simple to create. | Every change needs a new build. It does not respect QAS6 and QAS7. |
| B — Central configuration server | All services read their settings from one service. | All settings are in one place. | It is one more service to run and keep available. |
| C — Environment variables with profiles | Profiles hold the default values and environment variables replace them. | It is simple to use with Docker Compose. | Each change needs a restart. |

### Selected alternative

#### Authors

Alternative C was selected. It supports QAS5, QAS6 and QAS7 without adding another service. A restart is acceptable because the scenarios allow it.

#### Selected tactics

##### Authors

| Tactic | Use in Authors | Drivers |
|---|---|---|
| Defer binding | Settings are read at startup and the number of instances is set at deployment. | QAS5, QAS6, QAS7 |
| Encapsulate | Repositories hide where the databases are running. | QAS6 |
| Use an intermediary | The gateway hides the number of instances from clients. | QAS5 |

### Supporting tactics

#### Authors

- **Maintain multiple copies of computations:** several instances share the work during a peak (QAS5).
- **Startup validation:** wrong settings are found before Authors accepts requests (QAS6).
- **Retry:** temporary messaging failures are tried again before the message goes to the dead-letter queue (QAS7).

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### Authors

| ID | Design decision | Rationale |
|---|---|---|
| CFG-AUT-01 | Settings will be read from environment variables, with default values in the `local` and `deployment` profiles. | No change needs a new build. |
| CFG-AUT-02 | Settings will be checked at startup. | An invalid value is found immediately and its name is shown. |
| CFG-AUT-03 | The databases will be embedded in the `local` profile and will be servers in the `deployment` profile. | Local work is simple and instances can share data in deployment (QAS5, QAS6). |
| CFG-AUT-04 | The broker address and credentials will be settings. | Authors can use another broker after one restart (QAS6). |
| CFG-AUT-05 | Timeouts, prefetch, retries and the outbox interval will be settings. | The Administrator can adjust messaging to the demand (QAS7). |
| CFG-AUT-06 | The number of instances will be set in the deployment file. | Hardware is used according to demand (QAS5). |
| CFG-AUT-07 | The destination of `/api/authors` will be a gateway setting. | Requests can move from the monolith to Authors without affecting clients. |

### Constraints

#### Authors

| ID | Constraint | Origin |
|---|---|---|
| CON-CFG-AUT-1 | A change of settings needs only one restart of Authors. | QAS6 and QAS7 |
| CON-CFG-AUT-2 | A missing or invalid value stops the startup. | QAS6 |
| CON-CFG-AUT-3 | All instances use the same data. | QAS5 |
| CON-CFG-AUT-4 | The exchange name and routing keys are not configurable. | They are part of the contract with other services. |
| CON-CFG-AUT-5 | Passwords are never saved in the repository or shown in messages. | Design decision |

### Responsibility assignment rationale

#### Authors

| Element | Responsibility | Related drivers |
|---|---|---|
| Deployment file | Define the number of instances and the environment variables. | QAS5 |
| Profiles | Hold the default values of each environment. | QAS6 |
| Settings objects | Hold and check the values. | QAS6, QAS7 |
| Repositories | Access the configured databases. | QAS6 |
| Outbox publisher | Reserve each event before sending it, so two instances do not send it at the same time. | QAS5 |
| Shared photo storage | Give all instances access to the same photos. | QAS5 |
| Gateway | Distribute requests between the instances. | QAS5 |

### Connection of elements — Interface contracts

#### Authors

| Boundary | Input | Output / obligation |
|---|---|---|
| Startup | Profile and environment variables | Authors starts, or it stops and shows the name of the wrong setting. |
| Databases | Address and credentials of each side | Each side uses its own database. |
| Broker | Host, port, user and password | Authors publishes and receives events. If the broker is unavailable, the outbox keeps the events. |
| Scaling | Number of instances | The gateway sends requests to all instances through the same URL. |

The messaging settings are listed below.

| Setting | Purpose | Valid values |
|---|---|---|
| `AUTHORS_BROKER_TIMEOUT_MS` | Time to wait for an answer from the broker. | Greater than 0 |
| `AUTHORS_PREFETCH` | Number of messages received at a time. | Greater than 0 |
| `AUTHORS_MAX_RETRIES` | Number of retries before a message goes to the dead-letter queue. | 0 or greater |
| `AUTHORS_RETRY_DELAY_MS` | Time to wait between retries. | Greater than 0 |
| `AUTHORS_OUTBOX_INTERVAL_MS` | Time between checks for events waiting in the outbox. | Greater than 0 |

### Technical Memo

[Configurability — Authors microservice](Technical%20Memos/Configurability/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
| | Authors — QAS5: the shared photo storage is not chosen yet. | |
| | | Authors — QAS6: profiles and environment variables select the databases and broker. |
| | Authors — QAS7: the default messaging values are not defined yet. | |

### Analysis — Iteration 1

#### Authors

- **Goal:** the design allows Authors to be configured and scaled without code changes.
- **Trade-off:** environment variables are simple, but each change needs a restart.
- **Risk:** H2 and PostgreSQL may behave differently. The repositories will also be tested with PostgreSQL.
- **Limit:** all instances share the same databases, so more instances will not always improve performance.
- **Verification:** the checks in the technical memo will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### Authors

- Define the default value of each messaging setting.
- Choose the shared storage for the photos.
- Update the Kanban after the implementation and its tests.

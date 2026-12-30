# ADD — Configurability

Requirements and scenarios: [ADD.md](ADD.md).
The decisions apply to all services: Authors, Books, Genres, Readers, Lending and Users/Auth. Each service will have a technical memo with its own details. The first one is the [Authors memo](Technical%20Memos/Authors_Microservice.md).

## Step 1 — Review inputs

### Requirement

#### All services

The new architecture must keep the configurability of the monolith. The Administrator must be able to change the settings of each service without changing the source code. The drivers are QAS6 and QAS8. The related requirements are X-FR1, X-FR2, NFR6, BOK-FR9, RDR-FR7 and LEN-FR6.

QAS6 applies to all services. QAS8 applies to Books and Lending because they own the settings that the monolith already had.

### Variation and configuration points

#### All services

| Configuration point | When it can change |
|---|---|
| Role of the instance | Startup |
| Addresses and credentials of the databases | Startup |
| Address and credentials of the broker | Startup |
| Photo folder of Authors, Books and Readers | Startup |
| Bibliographic sources of Books | Startup |
| Notification channels and lending policies of Lending | Startup |
| Timeouts, prefetch, retries and outbox interval | Startup |
| CPU and memory limits | Deployment |
| Destinations of each service in the gateway | Deployment |

The number of query instances can also change while the system is running. This is described in [Elasticity](Elasticity.md).

## Step 2 — Establish goals and select inputs to be considered in the iteration

### Roadmap

| Iteration | Goal | Drivers / Related requirements | Design concepts to consider |
|---|---|---|---|
| Iteration 1 — All services | Allow each service to be configured without code changes. | QAS6, QAS8. Related: X-FR1, X-FR2, NFR6, BOK-FR9, RDR-FR7, LEN-FR6. | Environment variables, profiles, startup validation |

### Iteration 1

#### All services

The goal is to keep all settings outside the code and to find wrong values before a service accepts requests. The settings that already exist in the monolith will move to the service that owns them.

### Iteration 2

### Iteration 3

## Step 3 — Choose one or more elements of the system to decompose

### Elements to decompose

#### All services

- **Settings:** read and checked when each instance starts.
- **Database connection:** PostgreSQL for the command instance and MongoDB for the query instance.
- **Broker connection:** used to publish and receive events.
- **Photo storage:** shared by both roles of Authors, Books and Readers.
- **Settings of the monolith:** bibliographic sources, notification channels and lending policies.
- **Gateway routes:** one for reads and one for changes in each service.

## Step 4 — Choose one or more design concepts that satisfy the inputs of the iteration

### Design alternatives

#### All services

Question: where should the settings of each service be kept?

| Alternative | Organization | Benefits | Costs / limitations |
|---|---|---|---|
| A — Settings in the code | Values are written in the source code. | It is simple to create. | Every change needs a new build. It does not respect QAS6 and QAS8. |
| B — Central configuration server | All services read their settings from one service. | All settings are in one place. | It is one more service to run and keep available. |
| C — Environment variables with profiles | Profiles hold the default values and environment variables replace them. | It is simple to use with Docker Compose. | Each change needs a restart. |

### Selected alternative

#### All services

Alternative C was selected. It supports QAS6 and QAS8 without adding another service. A restart is acceptable because the scenarios allow it.

#### Selected tactics

##### All services

| Tactic | Use in each service | Drivers |
|---|---|---|
| Defer binding | Settings are read at startup. | QAS6, QAS8 |
| Encapsulate | Repositories hide where the databases are running. | QAS6 |

### Supporting tactics

#### All services

- **Startup validation:** wrong settings are found before the service accepts requests.

## Step 5 — Instantiate architectural elements, allocate responsibilities, and define interfaces

### Tactics and design decisions

#### All services

| ID | Design decision | Rationale |
|---|---|---|
| MS-01 | The destinations of each service will be gateway settings. | Requests can move from the monolith to each service without affecting clients. |
| MS-02 | The role of each instance will be a setting. | Both roles use the same build. |
| MS-10 | Settings will be read from environment variables, with default values in the `local` and `deployment` profiles. They will be checked at startup. | No change needs a new build, and an invalid value is found immediately. |
| MS-12 | Each setting of the monolith will be read only by the service that owns it. | A change does not restart other services. |

### Constraints

#### All services

| ID | Constraint | Origin |
|---|---|---|
| CON-CFG-1 | A change of settings needs only one restart of the affected instance. | QAS6 |
| CON-CFG-2 | A missing or invalid value stops the startup. | QAS6 |
| CON-CFG-3 | The exchange names and routing keys are not configurable. | They are part of the contract with other services. |
| CON-CFG-4 | Passwords are never saved in the repository or shown in messages. | Design decision |

### Responsibility assignment rationale

#### All services

| Element | Responsibility | Related drivers |
|---|---|---|
| Deployment file | Define the environment variables and the limits of each instance. | QAS6 |
| Profiles | Hold the default values of each environment. | QAS6 |
| Settings objects | Hold and check the values. | QAS6, QAS8 |
| Repositories | Access the configured database. | QAS6 |

### Connection of elements — Interface contracts

#### All services

| Boundary | Input | Output / obligation |
|---|---|---|
| Startup | Role, profile and environment variables | The instance starts, or it stops and shows the name of the wrong setting. |
| Database | Address and credentials | Each role uses its own database. |
| Broker | Host, port, user and password | The service publishes and receives events. If the broker is unavailable, the outbox keeps the events. |

The settings below exist in every service. `<SERVICE>` is replaced by the name of the service, such as `AUTHORS`, `BOOKS` or `LENDING`. The addresses and credentials of the databases and broker are also settings.

| Setting | Purpose | Valid values | Default |
|---|---|---|---|
| `<SERVICE>_ROLE` | Role of the instance. | `command` or `query` | None |
| `<SERVICE>_PHOTOS_DIRECTORY` | Folder of the photos. It is used only by Authors, Books and Readers. | An existing folder | Set by the profile |
| `<SERVICE>_BROKER_TIMEOUT_MS` | Time to wait for an answer from the broker. | Greater than 0 | 5000 |
| `<SERVICE>_PREFETCH` | Number of messages received at a time. | Greater than 0 | 20 |
| `<SERVICE>_MAX_RETRIES` | Number of retries before a message goes to the dead-letter queue. | 0 or greater | 3 |
| `<SERVICE>_RETRY_DELAY_MS` | Time to wait between retries. | Greater than 0 | 2000 |
| `<SERVICE>_OUTBOX_INTERVAL_MS` | Time between checks for events waiting in the outbox. | Greater than 0 | 1000 |
| `<SERVICE>_OLD_EVENT_FORMAT` | Whether the events of the service will also be sent in the previous format during the migration. | `true` or `false` | `false` |

The settings of the monolith will keep their names, values and checks.

| Service | Settings |
|---|---|
| Books | Bibliographic sources, their order, addresses and time limits |
| Lending | Notification channels and lending policy values |

The gateway will have two settings for each service.

| Setting | Purpose |
|---|---|
| `<SERVICE>_COMMAND_UPSTREAM` | Destination of the changes. |
| `<SERVICE>_QUERY_UPSTREAM` | Destination of the reads. |

The services that take part in a saga will use the same saga settings.

| Setting | Purpose | Valid values | Default |
|---|---|---|---|
| `LMS_SAGA_RETRY_DELAY_MS` | Time to wait before sending a saga event again. | Greater than 0 | 2000 |
| `LMS_SAGA_MAX_ATTEMPTS` | Number of attempts to send the start event before the saga is undone. | Greater than 0 | 5 |
| `LMS_SAGA_TIMEOUT_SECONDS` | Time to wait for the other services before the saga is undone. | Greater than 0 | 30 |
| `LMS_SAGA_WAIT_MS` | Time that the client request waits for the result of the saga. | 0 or greater | 10000 |

### Technical Memos

- [Authors microservice](Technical%20Memos/Authors_Microservice.md)

## Step 6 — Sketch views and record decisions

## Step 7 — Perform analysis of current design and review iteration goal and design objectives

### Design Kanban

| Not addressed | Partially addressed | Addressed in the design |
|---|---|---|
| | | QAS6: profiles and environment variables select the role, databases, broker and messaging values. |
| | | QAS8: Books and Lending keep the settings of the monolith. |

### Analysis — Iteration 1

#### All services

- **Goal:** the design allows each service to be configured without code changes.
- **Trade-off:** environment variables are simple, but each change needs a restart. The affected role stops for a short time unless a new instance starts first.
- **Risk:** H2 and PostgreSQL may behave differently. The repositories will also be tested with PostgreSQL.
- **Verification:** the checks in the technical memo of each service will be run after the implementation.

### Analysis — Iteration 2

### Analysis — Iteration 3

## Step 8 — Refine as necessary

### All services

- Define the final list of settings in the technical memo of each service.

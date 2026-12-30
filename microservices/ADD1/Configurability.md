# ADD1 — Iteration 6: Configurability

**In short:** the Project 1 settings stay the same, each one in the service that owns it. The role (C or Q), the number of instances and the time limits are also settings.

Requirements and scenarios: [ADD1.md](ADD1.md). Project 1 design: [Configurability](../../Docs/DocsMasterDegree/system-to-be/Configurability.md).

## Step 1 — Review inputs

Driver: QAS8. Requirement: NFR-6.

| Configuration point | Origin | Owner |
|---|---|---|
| Bibliographic sources, order and time limit | Project 1 | Books |
| Notification channels | Project 1 | Lending. Readers also uses the list, to check the choice of each reader. |
| Notification schedule and addresses | Project 1 | Lending |
| Parameters of the lending policies | Project 1 | Lending |
| Role of the process (C or Q), number of instances, limits of the controller | New | Deployment |
| Time limits, cache, database address | New | Each service |

**Limit found:** `compose.yaml` shows the settings of the notifications and the period of a standard loan. The other parameters of the lending policies keep the values inside the image.

## Step 2 — Goal

Keep the Project 1 options, and adjust the new behaviour without a new build.

## Step 3 — Elements to decompose

Settings of each service, the deployment file, and the images.

## Step 4 — Design concepts

### Alternatives

Question: where are the settings kept?

| Alternative | Benefits | Costs / limitations |
|---|---|---|
| G1 — In the code | Simple | Each change needs a new build. |
| G2 — Configuration server | One place, changes without a restart | One more service that must be available |
| G3 — Environment variables, checked at startup | It is what Project 1 already uses | Each change needs a restart. |

### Selected alternative — G3

It keeps the Project 1 mechanism. C and Q restart separately, so the reads continue.

### Selected tactics

- **Defer Binding:** values are read at startup or deployment (QAS8).
- **Restrict Dependencies:** only the owner reads its settings (QAS8).
- **Configuration-Driven Behavior:** the same image runs C or Q (DEC-02).

## Step 5 — Elements and responsibilities

| ID | Design decision | Rationale | State |
|---|---|---|---|
| CFG-01 | Settings are environment variables, checked at startup. | An invalid value is found immediately, as in Project 1. | Partial: the new ones are not checked |
| CFG-02 | The Project 1 settings keep their names and have one owner. The deployment file shows them. | Only the owner restarts (NFR-6). | Partial |
| CFG-03 | Each service has its own image, used by C and Q. The role and the number of instances are deployment settings. | A service can change alone (NFR-8), and C and Q always have the same version. | Missing: five services share one image |

### Technical memo

[Settings by service](Technical%20Memos/Configurability/SettingsByService.md): the name, the default value and the owner of each setting.

## Step 6 — Views

The startup check follows the [Project 1 sequences](../../Docs/DocsMasterDegree/system-to-be/Configurability.md#step-6--sketch-views-and-record-decisions), which do not change.

## Step 7 — Analysis

| Partially addressed | Addressed in the design |
|---|---|
| Values of the controller: they depend on E1 | QAS8 |

- **Trade-off:** simple, but a change needs a restart.
- **Verification:** change the lending period in the deployment file and restart only Lending. A new loan must use it. Use an invalid value: the service must not start.

## Step 8 — Next

Show the other parameters of the lending policies in `compose.yaml`. It is a small change.

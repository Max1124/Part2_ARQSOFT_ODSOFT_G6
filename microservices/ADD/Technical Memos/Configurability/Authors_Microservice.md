# Technical Memo — CFG-AUT: Authors microservice configurability

Related document: [Configurability](../../Configurability.md). Drivers: QAS5, QAS6 and QAS7. Related requirements: X-FR1 to X-FR3 and the non-functional requirements for availability, performance and hardware use in [ADD.md](../../ADD.md). This memo builds on the [Extensibility memo](../Extensibility/Authors_Microservice.md).

## Issue

Authors will depend on two databases, a message broker and a gateway. Their addresses and settings will be different on a developer's computer and in deployment. The number of Authors instances will also change with demand.

## Problem

How can the Administrator change the databases, the broker, the messaging behaviour and the number of instances without changing the source code?

## Summary of solution

Authors will read its settings from outside the code when it starts. It will check them and stop if a value is missing or invalid. The number of instances will be set in the deployment file.

## Factors

- A change of settings must not require code changes or recompilation.
- A change of settings must take effect after one restart of Authors only.
- An invalid value must stop the startup with a message that names the setting.
- Client URLs must stay the same for any number of instances.
- All instances must work with the same data.
- No event can be lost while the broker is down.

## Solution

| Decision | What will be configurable | Related patterns |
|---|---|---|
| CFG-AUT-01 | All settings will be kept outside the code. | All patterns |
| CFG-AUT-02 | The settings will be checked at startup. | All patterns |
| CFG-AUT-03 | The databases used by Authors. | Database per service, CQRS, Polyglot persistence |
| CFG-AUT-04 | The broker address and credentials. | Message broker |
| CFG-AUT-05 | Timeouts, retries and other messaging behaviour. | Domain events, Outbox, Saga |
| CFG-AUT-06 | The number of Authors instances. | Database per service, Message broker, Outbox |
| CFG-AUT-07 | The destination of `/api/authors` in the gateway. | Strangler fig |

### CFG-AUT-01 — External settings

Settings will be read from environment variables. A profile will group the default values for each environment:

- **`local`:** for work on a developer's computer.
- **`deployment`:** for the deployed service.

An environment variable will replace the default value of the profile. Passwords will have no default value in the `deployment` profile and will never be saved in the repository.

### CFG-AUT-02 — Startup validation

Authors will check all settings before it accepts requests. If a value is missing or invalid, Authors will stop and show the name of the setting. Passwords will never appear in the message.

A broker that is temporarily unavailable is not an invalid setting. In that case, Authors will still start and the outbox will keep the events.

### CFG-AUT-03 — Databases

| Profile | Command side | Query side |
|---|---|---|
| `local` | Embedded H2 | Embedded MongoDB |
| `deployment` | PostgreSQL server | MongoDB server |

Each side will have its own address and credentials. The code will access the data through repositories, so it will not depend on where the database is running.

### CFG-AUT-04 — Broker

The broker host, port, user and password will be settings. Authors can then use a different RabbitMQ server after one restart. The exchange name and routing keys will not be configurable because they are part of the contract with other services.

### CFG-AUT-05 — Messaging behaviour

| Setting | Purpose | Valid values |
|---|---|---|
| `AUTHORS_BROKER_TIMEOUT_MS` | Time to wait for an answer from the broker. | Greater than 0 |
| `AUTHORS_PREFETCH` | Number of messages received at a time. | Greater than 0 |
| `AUTHORS_MAX_RETRIES` | Number of retries before a message goes to the dead-letter queue. | 0 or greater |
| `AUTHORS_RETRY_DELAY_MS` | Time to wait between retries. | Greater than 0 |
| `AUTHORS_OUTBOX_INTERVAL_MS` | Time between checks for events waiting in the outbox. | Greater than 0 |

A message with an invalid format will go directly to the dead-letter queue because a retry cannot fix it. If Authors takes part in a saga, its step will use the same settings.

### CFG-AUT-06 — Number of instances

The Administrator will set the number of instances in the deployment file. The following rules will allow several instances to work together:

- The gateway will distribute the requests between the instances.
- All instances will use the same PostgreSQL and MongoDB databases.
- Photos will be kept in storage shared by all instances.
- All instances will read from the same queue, so each message will be handled by one instance.
- An instance will reserve an outbox event before sending it, so two instances will not send it at the same time.
- An older event will never replace newer data.

### CFG-AUT-07 — Gateway destination

The destination of `/api/authors` will be a gateway setting. During the migration, the Administrator will be able to send requests to the monolith or to Authors. Clients will keep using the same URL.

## Motivation and trade-offs

| Scenario | How the design supports it |
|---|---|
| QAS5 — Number of instances | The number will be changed in the deployment file, and all instances will share the same data. |
| QAS6 — Databases and broker | The profile and environment variables will select them at startup. |
| QAS7 — Messaging behaviour | The values will be read at startup, and the outbox will keep events while the broker is down. |

The main costs are:

- A change will only take effect after a restart.
- Changing to another database will not move the existing data.
- Differences between H2 and PostgreSQL may hide errors during local work.
- More settings will need to be documented and tested.
- The shared databases will limit how much performance improves with more instances.

## Alternatives

- **Settings in the code:** simple to create, but every change requires a new build. It does not respect QAS6 and QAS7.
- **Central configuration server:** all services read their settings from one place, but it is one more service to run and keep available.
- **Environment variables with profiles (selected):** simple to use with Docker Compose, but each change requires a restart.

## Pending issues

- Define the default value of each messaging setting.
- Choose the shared storage for the photos.

## Verification

These quality attribute scenarios will be considered during the implementation and verified after it has been completed.

- **QAS5:** change Authors from one instance to three. Requests must reach all instances, the data must be consistent and the URLs must stay the same.
- **QAS6:** start Authors with each profile and with a different broker. No code can change. A missing or invalid value must stop the startup and show the name of the setting.
- **QAS7:** change the messaging settings and restart Authors. The new values must be used and invalid messages must go to the dead-letter queue.
- **QAS7:** stop the broker and update an author. The event must be sent after the broker returns.
- **Regression:** all existing tests must pass.

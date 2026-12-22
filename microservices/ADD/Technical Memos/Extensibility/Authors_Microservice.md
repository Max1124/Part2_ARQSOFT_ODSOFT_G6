# Technical Memo — EXT-AUT: Authors microservice extensibility

Related document: [Extensibility](../../Extensibility.md). Drivers: QAS1, QAS2, QAS3 and QAS4. Related requirements: AUT-FR1 to AUT-FR8 and X-FR1 to X-FR3 in [ADD.md](../../ADD.md).

## Issue

In the monolith, authors, books and lendings share the same code and database. A change to authors can therefore affect other areas. The Authors microservice will have to grow without this problem.

## Problem

How can we add fields, queries, consumers and multi-service processes to Authors without changing services that are not involved?

## Summary of solution

Authors will own its data and publish an event for each change. Other services will keep their own copies of the data they need. Authors will do the same with the book and lending data used in its queries.

## Factors

- Client URLs and existing behaviour must stay the same.
- Only Authors can create or change authors.
- The books, co-authors and Top 5 queries need data owned by Books and Lending.
- New fields must not break existing consumers or the replay of older events.
- New consumers must be added without changing Authors.

## Solution

| Decision | Pattern | Use in Authors |
|---|---|---|
| EXT-AUT-01 | Strangler fig | The gateway will send `/api/authors` to the new service. |
| EXT-AUT-02 | Database per service | Only Authors will access the Authors databases. |
| EXT-AUT-03 | CQRS | Changes and complex queries will use separate models. |
| EXT-AUT-04 | Polyglot persistence | PostgreSQL will store authors and MongoDB will store the query data. |
| EXT-AUT-05 | Message broker | RabbitMQ will deliver events between services. |
| EXT-AUT-06 | Domain events | Events will say what happened, using the past tense. |
| EXT-AUT-07 | Outbox | The author and its event will be saved in the same transaction. |
| EXT-AUT-08 | Saga | Authors will be able to take part in a process that changes several services. |

### EXT-AUT-01 — Strangler fig

Functionality will leave the monolith one area at a time. The gateway will keep the same URLs and send each one to its new owner. When Authors is fully separated, the author code will be removed from the monolith.

### EXT-AUT-02 — Database per service

No other service will read or write the Authors databases. Services that need author data will keep a copy, which will be updated by events. Authors will be able to change its tables without breaking other services.

### EXT-AUT-03 — CQRS

- **Command side:** will create and update authors. It will also return author details and photos, so clients see their changes immediately.
- **Query side:** will answer the name search, books, co-authors and Top 5 queries. Its data will be updated by author, book and lending events.

A new query will change only the query side when the data it needs is already in the events.

### EXT-AUT-04 — Polyglot persistence

PostgreSQL suits the command side because it needs transactions for the author and the outbox. MongoDB suits the query side because each document can hold the data needed by a query. Both databases will belong only to Authors.

### EXT-AUT-05 — Message broker

Authors will publish to the `LMS.events` exchange. Each consumer will declare its own queue, so Authors will not need to know its consumers. A new service will receive past events through replay.

### EXT-AUT-06 — Domain events

| Event | Routing key | Published when |
|---|---|---|
| `AuthorCreated` | `authors.author.created.v1` | An author was registered. |
| `AuthorUpdated` | `authors.author.updated.v1` | An author's data was changed. |
| `AuthorDeleted` | `authors.author.deleted.v1` | An author's data was deleted. |

Each event will contain the author number, version, name and biography. Fields added later will be optional, and consumers will ignore fields they do not know. An incompatible change will require a new event version.

### EXT-AUT-07 — Outbox

The event will be saved in the outbox with the author change and will then be sent to RabbitMQ. If the broker is down, the event will stay in the outbox and be sent later. An event may arrive more than once, so consumers will ignore duplicates.

### EXT-AUT-08 — Saga

A saga splits a process into local steps, one per service. The service that receives the request will coordinate the steps. If a step fails, the completed steps will be undone by compensating actions.

When a process involves Authors, Authors will add only the handler for its step and the action that undoes it. Creating or updating an author will not need a saga because it changes only one service.

## Motivation and trade-offs

| Scenario | How the design supports it |
|---|---|
| QAS1 — New field | The field will be added to Authors and will be optional in the event. |
| QAS2 — New query | The query will be added to the query side without calling other services. |
| QAS3 — New consumer | The new service will add its own queue and use replay. |
| QAS4 — New process | Each involved service will add only its own step. |

The main costs are:

- Query data may be out of date for a short time.
- Some data will be stored in more than one service.
- Two database systems and a broker will be harder to operate than one database.
- Each saga step will need an action to undo it.

## Alternatives

- **Shared database:** simple to query, but a table change can break several services. It does not respect X-FR2.
- **Synchronous REST calls:** data is always current, but Authors depends on Books and Lending being available. New queries may also require changes in those services.
- **Events with local copies (selected):** services can change independently, but data takes a short time to become consistent.

## Pending issues

- Define how existing author data will be moved from the monolith.

## Verification

These quality attribute scenarios will be considered during the implementation and verified after it has been completed.

- **QAS1:** add an optional field, such as nationality. Existing consumers and older events must still work.
- **QAS2:** add a query for the authors of a genre. Only Authors must change.
- **QAS3:** add a test consumer. It must receive past events without changes to Authors.
- **QAS4:** add a test process with a step in Authors. When a later step fails, the Authors change must be undone.
- **Regression:** all existing tests must pass.

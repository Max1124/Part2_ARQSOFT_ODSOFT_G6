# Technical Memo — DEC: Service boundaries, Command and Query

Related iteration: [Decomposition](../../Decomposition.md). Drivers: QAS9, NFR-4, NFR-5, NFR-8.

## Issue

The monolith has one JAR and one database. Everything is deployed, scaled and stopped together.

## Problem

Which entities should become microservices, and how can they work together without sharing tables?

## Summary of solution

Each entity that can exist alone gets a service, divided into Command and Query. They exchange events and keep copies of what they read. The gateway keeps the URLs.

## Adopt the following tactics

- **Increase Semantic Coherence:** one owner for each entity.
- **Restrict Dependencies:** no shared database.
- **Use an Intermediary:** gateway and RabbitMQ.
- **Introduce Concurrency:** reads and changes in different processes.

## Factors

- The queries of the monolith join tables of several modules, and the results must stay the same.
- Clients cannot be affected.
- Class guidance asks for Command and Query in each microservice.
- Each service costs at least two Java processes.

## Solution

- **DEC-01:** Books, Authors, Genres, Readers, Lending and Users/Auth. `Fine`, `Photo` and `AuthorCorrespondence` stay with their owner.
- **DEC-02:** C and Q are the same image, with the setting `LMS_ROLE`. Q refuses changes, publishes nothing and has no scheduled work.
- **DEC-03:** C saves the change and its event together (outbox). The receiver saves the event before it confirms it (inbox). Repeated and old events are ignored. Today each service receives only the events of the **others**. Q must also receive the events of its own service.
- **DEC-04:** the gateway chooses by method. If Q does not answer, or does not find an item that is too recent, it asks C. The APIs have three layers.

| Layer | Element | Rule |
|---|---|---|
| Experience | Gateway | Only sends requests. No business rules. |
| Process | The orchestrators of P2-FR1, P2-FR2 and P2-FR3, inside C | Coordinate. Never write in the database of another service. |
| System | The six services | Own the data and the rules. |

- **DEC-05:** adding optional data is allowed. Removing or renaming needs a new version (`v2`), and both are published until nobody uses the old one. Pact is the proposed tool.

## Motivation and trade-offs

Each service changes, fails and scales alone. Reads continue when changes stop. The cost is more processes, repeated data, and reads that can be some seconds old.

## Alternatives

- **Two services:** simple, but does not separate the peak.
- **Four services, with one catalogue:** less hardware, but genres can stop the catalogue.
- **Six services (selected).**
- **One service for each table:** `Fine` and `Photo` can do nothing alone.
- **One process for each service, without C and Q:** half of the processes, but reads and changes compete and fail together.

## Pending issues

The event of a book, author or reader does not have the name of the photo file. Q needs it, as a new optional field.

## Verification

- `GET` must reach Q and the other methods must reach C. Q must refuse a change.
- Remove a field that a consumer uses: the build must fail (E7).
- The Project 1 API tests must pass through the gateway.

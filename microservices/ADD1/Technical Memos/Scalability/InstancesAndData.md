# Technical Memo — SCAL: Instances and data

Related iteration: [Scalability](../../Scalability.md). Driver: QAS3. Requirements: NFR-2 and NFR-7. Faculty basis: ARQSOFT Project 2, sections 1.2 and 1.3.1; C2 ASR-PERF; ODSOFT Project 2, section 1.4.2.

## Issue

Each service has one instance and one H2 file. A second process cannot open that file, so C and Q cannot share it.

## Problem

How can C, Q and more instances work together, without different data, conflicts or repeated work?

## Summary of solution

C has the original data in one H2 server. Each Q has its own copy, updated by events. Scheduled work belongs to C and is done by one instance at a time.

## Adopt the following tactics

- **Increase Resources:** more Q instances.
- **Maintain Multiple Copies of Data:** one database for each Q.

## Factors

- H2 is the database (class guidance).
- Loan and reader numbers are the count of the year plus one.
- The write lock, the unique keys and the versions are already in the database.

## Solution

- **SCAL-01:** the H2 of C runs in server mode, in its own container. The existing protections work between two processes, because they are in the database.
- **SCAL-02:** each Q has its own queue, so it receives all events, including the ones of its own C. A new Q:
  1. creates its queue, where new events wait;
  2. loads a snapshot of its C;
  3. applies the events that are newer than the snapshot;
  4. becomes ready.
- **SCAL-03:** an instance takes a lock before it does scheduled work. For notifications it also records the scheduled time, so another instance does not repeat it just after.

The instances of a C share one queue, and only one of them consumes it at a time (*single active consumer*). This keeps the order of the events.

**Limit of H2 found in the implementation:** H2 reuses the last result of a query. When a read happened during the commit of an event, a Q could answer with the old data until the next change: 5 of 60 changes in a test with 12 readers at the same time. The setting `OPTIMIZE_REUSE_RESULTS=FALSE` corrects it.

## Is H2 enough?

| Use | Mode of H2 | State |
|---|---|---|
| Each Q | Embedded file, as today | Already used in the project |
| One C | Embedded or server | Already used in the project |
| Two C at the same time | Server | To test |

The monolith sustained 150 requests per second with H2, and the most expensive operations were the login and the Top 5. The database is not the first limit.

## Motivation and trade-offs

There are no conflicts to solve, and reads scale. Changes do not scale, and the database of each C is a single point of failure for the changes of that service.

## Alternatives

- **C and Q in the same database:** simpler, but they compete and fail together.
- **Own database in each C:** repeated loan numbers and primary keys.
- **PostgreSQL for C:** better for several instances. It needs changes in the SQL that is specific to H2, in 3 classes. It is the plan if H2 in server mode fails.
- **MongoDB for Q (Polyglot Persistence):** documents ready to read, but the queries must be written again. If the PO confirms that it is mandatory, AuthorsQ is the first one: it has only six `GET` operations, and its Top 5 is one of the most expensive.
- **H2 for both, with a copy for each Q (selected).**

## Pending issues

- Test H2 in server mode with the current code.
- If there is no time for the snapshot, use the replay that already exists. It is slower, because it sends the history to all services.

## Verification

*Planned, not run yet.*

- Create two loans and register two readers at the same time, in two C: no repeated number.
- Run the notification check with two LendingC: one message for each reader.
- Change 100 books: BooksQ is equal to BooksC after 5 seconds.

# Technical Memo — PERF: Expensive operations and remote waits

Related iteration: [Performance](../../Performance.md). Drivers: QAS1, QAS2 and QAS10. Requirements: NFR-2 and NFR-9. Faculty basis: ARQSOFT Project 2, section 1.3.1; C2 ASR-PERF. NFR-9 is a decision of the group.

## Issue

The monolith sustains 150 requests per second, and the goal is 188 with the same 2 CPUs. Also, in BooksC and ReadersC all changes stop while one of them waits for another service.

## Problem

How can the LMS answer more requests without more CPU, and stop a slow service from delaying the others?

## Summary of solution

Remove the calculations that repeat, isolate the login, make the remote requests before taking the write lock, and keep the gateway step short.

## Adopt the following tactics

- **Introduce Concurrency:** C and Q, and login apart from the reads.
- **Maintain Multiple Copies of Computations:** reports kept for a short time.
- **Reduce Computational Overhead:** fewer queries and a shorter lock.

## Factors

- Login, Top 5 books and Top 5 authors use about half of the response time ([baseline](../../ADD1.md#baseline--what-was-measured)).
- The cost of the login is intentional: BCrypt is slow to protect the passwords.
- No operation can be slower than in the monolith (NFR-9). Most of them take 3 to 15 ms there.
- A book can never keep a genre that does not exist.

## Solution

- **PERF-01:** login is a `POST`, so it goes to UsersC. A peak of logins delays only new logins and changes of accounts. The other services check the token alone.
- **PERF-02:** ask first, block later.
  - *BooksC:* reserve the genre, take the lock, check that the genre is still open, save.
  - *ReadersC:* create the account, reserve the genres, take the lock, check, save.
  - If the registration of a reader fails in the middle, it can be repeated. Users/Auth already returns the same account when the username and password are the same.
- **PERF-03:** each Q keeps the Top 5 and the reports for 60 seconds *(proposed)*. The authors of a list are loaded together, and only the suggestions that are shown are requested. Details and searches are not kept, because they must show changes quickly.
- **PERF-04:** the gateway uses the same connections again and has no business rules. Reads use only the copy of their Q. Sending events happens after the answer, so it does not delay the client.

## Motivation and trade-offs

The work that is removed is the one that costs most. The reports can be 60 seconds old. The login does not become faster: it only stops delaying the others.

## Alternatives

- **More hardware:** not parsimonious (NFR-3).
- **Prepare each report when an event arrives:** faster reads, but more code and more work for each event.
- **Shared cache such as Redis:** one more service to run.
- **A cheaper password hash:** faster login, but less secure.
- **Reports kept for a short time, and no remote wait in the lock (selected).**

## Pending issues

- The registration of a reader and of a book waits for other services, which the monolith does not do. If E1 shows that they are slower, there are two options: check the genre in the local copy and confirm it later, or ask the group to exclude these operations from NFR-9.
- Two runs never give exactly the same number. The group must agree on how to compare them. Proposal: the median of 3 runs of each version.
- The reservation of genres in Readers uses the reader number, which exists only after the lock. It needs another key.

## Verification

*Planned, not run yet. Only the [baseline](../../ADD1.md#baseline--what-was-measured) of the monolith was measured.*

- E1: the k6 test of the group, before and after, comparing each operation (QAS10). Measure PERF-03 alone, to know its effect.
- E2: delay Genres and Users/Auth, and measure the other changes.
- Register a book and delete its genre at the same time: no book can stay without a genre.

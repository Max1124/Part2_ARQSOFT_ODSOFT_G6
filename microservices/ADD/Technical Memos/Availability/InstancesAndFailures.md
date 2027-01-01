# Technical Memo — AVAI: Instances, failures and updates

Related iteration: [Availability](../../Availability.md). Drivers: QAS5 and QAS7. Requirements: NFR-1, NFR-7, NFR-8. Faculty basis: ARQSOFT Project 2, section 1.3.1; C2 ASR-AVAIL; ODSOFT Project 2, sections 1.4.1 and 1.4.2.

## Issue

There is one process for each service. A failure or an update stops its reads and its changes.

## Problem

How can the reads continue when a process fails or is updated, and how can the other services continue?

## Summary of solution

C and Q in different processes, managed by Docker Swarm. The gateway uses C when Q stops. The other services continue with their local copies.

## Adopt the following tactics

- **Redundancy:** reads can be answered by Q or by C.
- **Restart:** Swarm replaces an instance that stops.
- **Health check** and **Removal from Service:** only ready instances receive requests.
- **Graceful Degradation:** the other services continue with their local copies.
- **Retry:** saved events are sent again when RabbitMQ returns.
- **Rollback:** an unhealthy version is replaced by the previous one.

## Factors

- NFR-7 asks for two instances of each service, and hardware is limited. One C and one Q are two instances *(to confirm)*.
- A confirmed change cannot be lost.
- C1 does not ask for absolute resistance to failures.

## Solution

- **AVAI-01:** reads have two places, Q and C. Changes have one, and Swarm restarts it. Each process has two different checks.

| Check | Question | When it fails |
|---|---|---|
| Alive | Is the process working? | It is replaced. |
| Ready | Can it answer with its data? | It receives no requests. |

  A failure of RabbitMQ does not make an instance *not ready*. If it did, one failure would remove all services.

- **AVAI-02:** in an update, the new instance starts and becomes ready before an old one stops. After 3 failed checks in 60 seconds *(proposed)*, Swarm returns to the previous version of that service. For some time two versions use the same database, so an update can only **add** tables or columns.
- **AVAI-03:** the wait for another service changes from 10 to 2 seconds *(proposed)*. Changes are saved with their event, which is sent when RabbitMQ returns.

## Motivation and trade-offs

A failure of C or Q does not stop the reads. Changes of one service can stop for up to 60 seconds. While C answers for Q, it can become slower. The gateway, RabbitMQ and the databases still have one instance.

## Alternatives

- **One process for each service with a fast restart:** less hardware, but reads also stop.
- **Two C and two Q for each service:** changes also continue, but 24 processes share 2 CPUs.
- **Copies of databases, broker and gateway:** much more hardware, with little gain on one machine.
- **One C and one Q, with C as the second place for reads (selected).**

## Pending issues

- Confirm if NFR-7 needs two instances of each role.
- After the update ends, Swarm replaces a failed instance but does not return to the previous version. Confirm with ODSOFT if this is enough.
- The pipelines still deploy the monolith.

## Verification

- E4, **run** on 2027-01-01: a Q, a C, a whole service and RabbitMQ were stopped during reads and changes. The reads continued, except in a service with C and Q stopped. No confirmed change was lost ([evidence](../../Evidence/Failures/README.md)).
- E6, *not run yet*: deploy a good version, one that never becomes ready, and one that becomes unhealthy.

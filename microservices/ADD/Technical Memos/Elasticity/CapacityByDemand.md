# Technical Memo — ELAS: Capacity by demand

Related iteration: [Elasticity](../../Elasticity.md). Driver: QAS4. Requirement: NFR-3. Faculty basis: ARQSOFT Project 2, section 1.3.1; C2 ASR-ELAST.

## Issue

Peaks occur seldom, but capacity is fixed. It is too much in normal demand or too little in a peak.

## Problem

How can the LMS have more read capacity only while it is needed, without losing requests?

## Summary of solution

A small controller watches the reads and changes the number of BooksQ instances between 1 and 2.

## Adopt the following tactics

- **Monitor:** the controller measures the read rate and the CPU of each Q.
- **Schedule Resources According to Demand:** it adds or removes one instance.
- **Bound the Use of Resources:** there is a minimum and a maximum of instances.

## Factors

- Docker Swarm does not change the number of instances by itself.
- A Q needs time to start and load its data.
- Peaks are above 150 requests per second (NFR-2).

## Solution

- **ELAS-01:** the controller uses the read rate for each Q, and CPU as a second signal. Response time is recorded but does not decide, because it can grow for other reasons.
  - The distance between 70% and 30% stops the number from going up and down all the time.
  - If the controller stops, the number stays the same and Books continues.
  - The service, the minimum and the maximum are settings. Another Q can use the same controller.
- **ELAS-02:** a Q that will stop receives no new requests, finishes the current ones, and stops.

## Motivation and trade-offs

The extra instance exists only during the peak. The cost is a delay at the start of the peak, and one more element to test.

## Alternatives

- **Always the maximum:** not parsimonious.
- **By hand:** simple, and it is the plan if there is no time for the controller. It depends on a person.
- **Kubernetes:** complete, but heavier and new for the group.
- **Docker Swarm with a controller (selected).**

## Verification

*Planned, not run yet.*

E3: normal demand, peak, normal demand. Record instances, CPU, memory, p95 and errors in time. Keep demand near a limit for 10 minutes: the number cannot change repeatedly.

# Technical Memo — CFG: Settings by service

Related iteration: [Configurability](../../Configurability.md). Driver: QAS8. Requirement: NFR-6. Faculty basis: ARQSOFT Project 2, section 1.2 (preserve the existing configurability).

## Issue

The monolith had all settings in one place. With six services, each setting needs an owner. The new design also adds instances and time limits.

## Problem

How can the Administrator keep the Project 1 options and adjust the new behaviour, without changing code?

## Summary of solution

Settings are environment variables with default values, checked at startup. Each one belongs to one service.

## Adopt the following tactics

The same as in Project 1:

- **Defer Binding:** values are read at startup, not in the build.
- **Restrict Dependencies:** only the owner reads its settings.
- **Configuration-Driven Behavior:** the same image runs as C or as Q.

## Factors

- Names and rules of Project 1 cannot change.
- An invalid value must be found at startup.
- The limits of the controller will change after the measurements.

## Solution

- **CFG-01:** new settings of the services.

| Setting | Service | Default *(proposed)* |
|---|---|---|
| `LMS_ROLE` (`command` or `query`) | All | No default |
| `LMS_INSTANCE` | Q | 1. Each Q of the same service needs a different one. |
| `LMS_DATABASE_URL` | All | No default |
| `LMS_REPLY_TIMEOUT_MS` | BooksC, ReadersC | 2000 |
| `LMS_REPORT_CACHE_SECONDS` | Q of Books, Authors, Genres and Readers | 60 |
| `LMS_SAGA_...` (exist) | GenresC, ReadersC, LendingC | As today |

- **CFG-02:** `BIBLIOGRAPHIC_SOURCES` stays in BooksC. `lending.*` and `notification.*` stay in LendingC. The exception is `NOTIFICATION_CHANNELS`: ReadersC also needs it, to refuse a channel that is not active, so both receive the same value. Spring accepts all of them as environment variables. `compose.yaml` already shows the notifications and the loan period. The other parameters of the policies are missing.
- **CFG-03:** one image for each service, with the commit as its version. The minimum and maximum of each Q and the limits of the controller are in the deployment file.

Names of events, queues and paths are contracts, so they are not settings.

## Motivation and trade-offs

The mechanism of Project 1 does not change, and a service can change alone. Each change needs a restart, and there are more settings to test.

## Alternatives

- **Values in the code:** each change needs a new build.
- **Configuration server:** one more service that must be available.
- **Environment variables (selected).**

## Pending issues

`minimumReaderAge` has no effect today: `BirthDate` is created with `new`, so Spring does not give it the value and the minimum age is 0. It comes from the monolith. Correcting it would refuse registrations that are accepted today.

## Verification

*Planned, not run yet.*

- Change each setting and restart only its owner. Invalid values must stop the startup.
- Repeat the Project 1 configuration tests.

# Evidence — What happens when something stops (E4 and E5)

This is the evidence of QAS5 and QAS6. The decisions are in [Availability](../../Availability.md).

## Conditions

- Code: commit `486b38b`, on 2027-01-01.
- The 12 real Java processes, each with its own H2 database, the gateway and RabbitMQ.
- They ran as processes on one Linux machine, without Docker. The stop is a normal stop of the process, not a crash.
- One run of each failure, with few requests: about 16 reads per second, and 1 change per second in Books and 1 in Authors. This tests continuity, not performance.

## E4 — Failures

Three steps: 15 seconds of normal operation, 60 seconds with something stopped, and 75 seconds after the start command. All requests use the gateway.

| Stopped | Reads answered | Changes of Books while stopped | Changes of Authors while stopped | Changes of Books accepted again | Confirmed changes lost |
|---|---|---|---|---|---|
| BooksQ | 2848 of 2850 (99.93%) | 62 of 62 | 62 of 62 | Never stopped | 0 of 303 |
| BooksC | 2900 of 2900 (100%) | 0 of 63 | 63 of 63 | After 9 s | 0 of 231 |
| BooksC and BooksQ | 2644 of 2945 (89.78%) | 0 of 65 | 65 of 65 | After 16 s | 0 of 226 |
| RabbitMQ | 2990 of 2990 (100%) | 65 of 65 | 66 of 66 | Never stopped | 0 of 310 |

The monolith, in its [restart test](../../../../performance/results/as-is-summary.md), failed 6.3% of 1801 reads, and nothing worked during that time.

### Observed, and why

- **BooksQ stopped:** BooksC answered 234 of the 236 reads of Books. The gateway asks C when Q does not answer (AVAI-01). Two reads received `403` while BooksQ was closing.
- **BooksC stopped:** the reads did not notice, because BooksQ has its own copy. The changes of Books received `502` in less than 0.1 seconds.
- **The whole Books service stopped:** only the reads of Books failed. Authors, Genres, Readers and Lending answered everything, because they use local copies (AVAI-03).
- **RabbitMQ stopped:** nothing failed. The changes were saved with their events, and the events were sent when RabbitMQ returned.

### Against QAS5

| Measure | Result |
|---|---|
| At least 99% of the reads succeed | Yes, except when C and Q of the same service stop together (89.78%). The other services stayed at 100%. |
| Changes accepted again within 60 seconds | Yes: 9 and 16 seconds after the start command |
| Refused requests answer within 3 seconds | Yes: 0.1 seconds or less |
| 0 confirmed changes lost | Yes |

### How to repeat

`verify.ps1` creates the data. With the demo running, in the root of the repository:

```
powershell -ExecutionPolicy Bypass -File microservices/verify.ps1
python microservices/ADD/Evidence/Failures/probe.py books-q
python microservices/ADD/Evidence/Failures/probe.py books-c
python microservices/ADD/Evidence/Failures/probe.py books-c books-q
python microservices/ADD/Evidence/Failures/probe.py rabbitmq
```

Files: [probe.py](probe.py) sends the requests, stops the process and counts the answers. [results.txt](results.txt) has the complete output.

## E5 — Processes that change several services

These are the scenarios of [`verify.ps1`](../../../verify.ps1), with real requests. 98 checks, 0 failures.

| Process | What was stopped | Observed |
|---|---|---|
| P2-FR1, join two genres | ReadersC, and then GenresC restarted in the middle | The answer was `202`. BooksC had already moved the book. After the time limit (30 seconds), the book returned to its genre. The process ended as `UNDONE` when ReadersC returned. A new attempt worked. |
| P2-FR2, close a membership | UsersC | The answer was `202`, and LendingC had already blocked the reader. After the time limit, the reader could borrow again. The process ended as `UNDONE` when UsersC returned. |
| P2-FR3, lost copy | Nothing | Completed. The failure of a step was not tested with the real processes, only in Java tests. |

**Cause:** the orchestrator saves the state before it sends a command, and each step can be undone (AVAI-04). So QAS6 was achieved in P2-FR1 and P2-FR2: no service stayed in a partial state, also after a restart.

To repeat: `verify.ps1 -OnlyConsolidation` and `verify.ps1 -OnlyClosure`. The complete output is in [processes.txt](processes.txt).

## Limits

- One run of each failure, and only Books was stopped.
- The start was a command, and the times count from that command. The automatic restart was not tested. `compose.yaml` restarts a container that crashes.
- A stop is not a crash, and a slow service was not tested (E2).
- The times are of this machine. With Docker they can be different.

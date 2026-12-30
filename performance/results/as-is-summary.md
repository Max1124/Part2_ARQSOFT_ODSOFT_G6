# As-is evidence

Monolith built from commit 5963b8f. Uncommitted code changes: 0. Started 2026-12-30T20:50 UTC.

## Resources at rest

| Sample | CPU | Memory |
|---|---|---|
| 1 | 3.05% | 307.1MiB / 1GiB |
| 2 | 3.21% | 306.8MiB / 1GiB |
| 3 | 2.98% | 306.8MiB / 1GiB |
| 4 | 0.29% | 306.3MiB / 1GiB |
| 5 | 0.33% | 306.3MiB / 1GiB |

## Performance

Reports, each one after a restart and a warm-up of 120 seconds:

- [Run 1](all-202612302115.md)
- [Run 2](all-202612302138.md)
- [Run 3](all-202612302202.md)

## Resources after the load

| Sample | CPU | Memory |
|---|---|---|
| 1 | 3.01% | 793.5MiB / 1GiB |
| 2 | 0.26% | 793MiB / 1GiB |
| 3 | 0.31% | 792.9MiB / 1GiB |
| 4 | 0.31% | 792.9MiB / 1GiB |
| 5 | 0.29% | 792.9MiB / 1GiB |

## Restart during reads

10 reads per second for 180 seconds, with one restart. Report: [books-get-202612302206.md](books-get-202612302206.md)

- Time from the restart until the monolith was ready: 16 seconds
- Failed reads: 6.3% of 1801

# Performance tests

These tests measure the monolith, to find Y and the baseline for PF1 and PF2. The same script can test the microservices later through `BASE_URL`.

You need Docker and k6. Run every command from this folder.

## Start the monolith

```powershell
docker compose up -d --build --wait
```

This starts the monolith with 2 CPUs and 1 GB of memory, with 5000 books, 2500 authors, 3000 readers and 30500 lendings. All lendings are from the last year. Google Books, Open Library and API Ninjas are replaced by mocks. Notifications are off.

## Run the tests

Restart the monolith before each test. This restores the original data.

```powershell
docker compose restart monolith; docker compose up -d --wait
```

1. **Ramp-up:** finds the highest rate that stays within the limits.
   ```powershell
   k6 run -e RATES=10,20,40,80,160,320 k6/tests.js
   ```
   Then repeat with smaller steps around the limit.
2. **Sustained:** holds that rate for 10 minutes. Replace 100 with the rate found.
   ```powershell
   k6 run -e RATES=100 -e STEP_TIME=600 k6/tests.js
   ```
3. **Per module:** `authors`, `books`, `genres`, `readers`, `lending` or `users`. One operation also works, for example `authors.top5`.
   ```powershell
   k6 run -e ONLY=authors -e RATES=10,20,40,80,160,320 k6/tests.js
   ```

Each test saves a report in `results`. A step is within the limits when at most 5% of its requests take over 2 seconds, fail or cannot be sent. Rejected lendings are shown separately, see below.

To check that every operation works, without load:

```powershell
k6 run -e CHECK=1 k6/tests.js
```

## Options

| Option | Default | Meaning |
|---|---|---|
| `RATES` | `10,20,40,80,160` | Requests per second of each step |
| `STEP_TIME` | `60` | Seconds of each step |
| `ONLY` | all | One module or one operation |
| `MAX_VUS` | `300` | Requests that can wait at the same time |
| `SHOW_ERRORS` | off | `1` prints every failed request |
| `BASE_URL` | `http://localhost:18080` | System to test |

The variables `LMS_CPUS`, `LMS_MEMORY` and `MOCK_DELAY_MS` change the hardware and the delay of the mocks. Set them before `docker compose up`.

## Before trusting the results

- **The request mix in `k6/mix.json` is a proposal.** The group must agree on it, because Y depends on it.
- **Give the microservices the same total CPU and memory as the monolith.**
- **Close other programs and containers.** k6 runs on the same computer.
- **The monolith rejects many lendings created at the same moment.** It numbers a lending with the count of the year plus one, so two requests can get the same number. In a 10-second burst with only lending changes at 60 requests per second, 69% of the new lendings were rejected. This is a defect and not a lack of capacity, so the report shows these requests in their own column and they do not count against the limits.
- **Not tested:** photo uploads and deletions, author confirmation for ISBN registration, and P2-FR1 to P2-FR3, which the monolith does not have.
- `readers.listAll` returns all 3000 readers, so its weight in the mix is 0. `ONLY=readers.listAll` still tests it.

## Remove everything

```powershell
docker compose down -v
```

This also deletes the test data, which is created again on the next start.

# Project 2 pipelines (draft, not yet run on a Jenkins)

The Project 1 pipelines in `jenkins/` stay as they are. These are for the microservices.

| File | Does |
|---|---|
| `Jenkinsfile.ci` | unit tests, **consumer-driven contract tests**, SpotBugs, PIT on the lost-copy saga (threshold 70%), package, container images tagged with the build number |
| `Jenkinsfile.cd` | rolling deploy to staging, smoke test, k6 load test, approval, rolling deploy to prod |
| `../../deploy/p2/rollout.sh` | replaces one service at a time, waits for it to be healthy, goes back to the previous tag if one fails |
| `../../deploy/p2/compose.env.yaml` | overlay of `compose.yaml` per environment: image tag, only the gateway published (staging 18090, prod 18100) |

Azure VM, IPs and commands: [AZURE-VM.md](AZURE-VM.md). Local Jenkins: `bash jenkins/local/start-jenkins.sh`, then create the same two jobs (see AZURE-VM.md).

Measured locally: PIT on `lostcopy` kills 91% of 57 mutations (the old choreography had 76%); SpotBugs reports 1 issue in the project.

## What was verified and what was not

Verified on a Mac without Docker: the Maven commands of `Jenkinsfile.ci` (tests, contract tests, PIT, SpotBugs).
**Not verified:** the Jenkins jobs, `docker build`, `rollout.sh`, the overlay (needs Docker Compose 2.24+) and the k6 run. Test them on the machine with Docker.

## Open decisions (team)

- **Rollout and release strategy per student (ODSOFT):** `rollout.sh` is a rolling rollout. A release strategy (canary or blue/green, feature flag) is still to choose; each student must have their own.
- **Two instances (ODSOFT):** solved by Mk's Command/Query split (commit `80fcfbd`): every service runs as `-c` and `-q`, each with its own database, so production has 12 application instances. `rollout.sh` replaces them one at a time (Q first), so the other instance of the service keeps answering.
- **Memory:** 12 JVMs of `-Xmx256m` plus RabbitMQ, Mailpit and nginx need about 6 GB per environment (Mk: "6 GB free in Docker"). Staging and prod together need about 12 GB, so the B4as_v2 (16 GB) is required, and Jenkins and the Project 1 services must be stopped or the load test will be distorted.
- **Provisioning as code (20%):** not started. Needs a decision on where staging and prod run (VMs from `deploy/setup-vm.sh`, or Docker hosts) and a tool (Ansible or Terraform).
- **Provider verification of contracts** is local to this repo (one codebase). The CI stage runs it for the saga events only.
- The staging smoke test does a real login and a read through the gateway; consider also running `microservices/verify.py` once the pipeline can run it inside the compose network.

## Release strategy (Student C, P2-FR3)

Rollout (how the code reaches an environment) and release (who can use it) are separate.

- **Rollout:** `Jenkinsfile.cd`, rolling replacement per process with health check and rollback (`deploy/p2/rollout.sh`).
- **Dark launch:** `deploy/p2/compose.env.yaml` starts LendingC with `LMS_LOSTCOPY_EXPOSURE_PERCENT=0`, so the report is deployed but answers 404.
- **Progressive exposure:** `Jenkinsfile.release` sets 10%, 50%, 100% of the lendings through `PUT /api/lendings/loss-feature` (admin only). A lending always gets the same answer for the same percentage.
- **Automatic revocation:** after each step the job probes the gateway and the lending API. One failed probe sets 0% again and fails the build.
- **Kill switch:** run the job with `KILL` ticked, or call the endpoint with `{"percent": 0}`.
- The percentage is in memory: a restart of LendingC goes back to the configured start value (0 in staging and prod), so a release is run again after a deploy.
- Jenkins credentials needed: `lms2-librarian` and `lms2-admin` (user name and password). Both and the three jobs are created by `bootstrap-jenkins.sh`.

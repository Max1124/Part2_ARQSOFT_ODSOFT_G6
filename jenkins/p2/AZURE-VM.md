# Azure VM for the Project 2 pipelines

Same VM as Project 1. Nothing secret is in this file: no keys, no passwords, no colleague IP addresses (keep those in the vault runbook `WIKI/ODSOFT.md`).

## Checklist for the first session (do in this order)

1. **Mac** (with `az login` done): resize the VM and open the ports. The script is idempotent; IPS is the list of allowed addresses (see the vault runbook) plus your own (`curl -4 https://api.ipify.org`).
   ```bash
   IPS="<YOU>/32 <COLLEAGUE1>/32 <COLLEAGUE2>/32" bash deploy/p2/provision-azure.sh
   ```
   Add your address to the `SSH`, `Jenkins-8080` and `Apps-8081-8083` rules too when it changed (they are the Project 1 rules).
2. **Mac:** `ssh -i ~/.ssh/ARQSOFT-ODSOFT_key.pem azureuser@arqsoft-odsoft.austriaeast.cloudapp.azure.com`, then check `free -m` shows about 16 GB.
3. **VM:** get the code and install Docker and k6.
   ```bash
   git clone git@github.com:Max1124/Part2_ARQSOFT_ODSOFT_G6.git   # or: cd Part2_ARQSOFT_ODSOFT_G6 && git pull
   cd Part2_ARQSOFT_ODSOFT_G6
   sudo bash deploy/p2/setup-vm-p2.sh
   ```
   If `git clone` asks for access, use HTTPS or add the VM's deploy key to the repository.
4. **Jenkins** (port 8080): create the API token, then `bash jenkins/p2/bootstrap-jenkins.sh` (see "One-time setup" below). Run `lms2-ci` (build with parameters, `BUILD_IMAGES` ticked). Note the build number.
5. Run `lms2-cd` with `IMAGE_TAG` = that number. It deploys staging, smoke tests it, load tests it, waits for approval, then deploys prod. Then run `lms2-release` on staging: it opens the lost-copy report 10%, 50%, 100% with probes.
6. Check from your Mac: `curl -fsS http://arqsoft-odsoft.austriaeast.cloudapp.azure.com:18090/health` and the same on 18100.
7. **Deallocate** when finished: `az vm deallocate -g $RG -n ARQSOFT-ODSOFT`.

If something fails, see "Problems" at the end. Tested by hand on 2026-12-31: VM resize, `setup-vm-p2.sh`, image build, `rollout.sh`, and `verify.py` (full and lost-copy) on the VM. Not yet run: the Jenkins jobs themselves.

## The VM

| Item | Value |
|---|---|
| VM / user | `ARQSOFT-ODSOFT`, user `azureuser`, Ubuntu 24.04, Austria East, B2ls_v2 (2 vCPU, 4 GB), to be resized to B4as_v2 (4 vCPU, 16 GB), see below |
| DNS | `arqsoft-odsoft.austriaeast.cloudapp.azure.com` |
| Public IP | `68.210.204.104` (static, Standard SKU) |
| Resource group / NSG | `ARQSOFT-ODSOFT_GROUP` / `ARQSOFT-ODSOFT-nsg` |
| Jenkins | `http://arqsoft-odsoft.austriaeast.cloudapp.azure.com:8080` |
| Project 1 environments | dev 8081, uat 8082, prod 8083 (systemd, `deploy/setup-vm.sh`) |
| Project 2 environments | staging **18090**, prod **18100** (Docker Compose, gateway only) |

## Memory: decision

Each environment runs 12 Java processes (6 services, each as Command and Query, `-Xmx256m` each) plus RabbitMQ, Mailpit and nginx: about 6 GB per environment. Jenkins and the Project 1 environments use about 2 GB. Staging and prod together need about 12 GB, so **the VM is resized to B4as_v2 (4 vCPU, 16 GB)** (decided 2026-12-30, paid with the student credit). Do not leave the Project 1 services running during a load test (`sudo systemctl stop lms@dev lms@uat lms@prod`). Do it once, in Cloud Shell. Deallocating first avoids a size that is not available on the current host:

```bash
RG=ARQSOFT-ODSOFT_GROUP
az vm deallocate -g $RG -n ARQSOFT-ODSOFT
az vm resize -g $RG -n ARQSOFT-ODSOFT --size Standard_B4as_v2
az vm start -g $RG -n ARQSOFT-ODSOFT
az vm show -g $RG -n ARQSOFT-ODSOFT --query hardwareProfile.vmSize -o tsv   # Standard_B4as_v2
```

`Standard_B4ms` failed on 2026-12-31 (no capacity in Austria East, and its NIC had accelerated networking, which `provision-azure.sh` now turns off); `Standard_B4as_v2` worked. If a size is refused, try `Standard_B4als_v2` or `Standard_D4s_v5`, or request quota in the portal. The static IP and DNS do not change. The hourly price is about twice that of B2s, so deallocate after every session. To go back, run the same commands with `Standard_B2ls_v2`.

## One-time setup

From your Mac, in Cloud Shell or any shell with `az`:

```bash
RG=ARQSOFT-ODSOFT_GROUP
NSG=ARQSOFT-ODSOFT-nsg
az vm start -g $RG -n ARQSOFT-ODSOFT
# Open the Project 2 gateways to the same addresses as Jenkins (use your own list in $IPS, as in the vault runbook)
az network nsg rule create -g $RG --nsg-name $NSG -n Apps-P2 --priority 330 --direction Inbound --access Allow --protocol Tcp --source-address-prefixes $IPS --destination-port-ranges 18090 18100
```

On the VM (`ssh -i ~/.ssh/ARQSOFT-ODSOFT_key.pem azureuser@arqsoft-odsoft.austriaeast.cloudapp.azure.com`):

```bash
git clone git@github.com:Max1124/Part2_ARQSOFT_ODSOFT_G6.git   # or git pull if it exists
cd Part2_ARQSOFT_ODSOFT_G6
sudo bash deploy/p2/setup-vm-p2.sh     # Docker, Compose plugin, k6, jenkins in the docker group
```

Then create the credentials and the three pipeline jobs as code. Create an API token first (Jenkins, your user, Security, Add new token):

```bash
export JENKINS_USER=<user> JENKINS_TOKEN=<token>
bash jenkins/p2/bootstrap-jenkins.sh                  # jobs lms2-ci, lms2-cd, lms2-release and the credentials lms2-librarian, lms2-admin
RUN=1 bash jenkins/p2/bootstrap-jenkins.sh            # the same, and then runs CI, CD (staging and prod) and the release of staging
```

Before the code is on GitHub, test the pipelines from a copy of the working tree: copy it to the VM with `rsync` (excluding `.git` and `target`), then `LOCAL_DIR=~/wip bash jenkins/p2/bootstrap-jenkins.sh` (it turns the directory into a Git repository that Jenkins reads). After the push, run the script again without `LOCAL_DIR`.

| Job | Script Path | Trigger |
|---|---|---|
| `lms2-ci` | `jenkins/p2/Jenkinsfile.ci` | GitHub webhook (rule `GitHub-webhook` already allows port 8080) |
| `lms2-cd` | `jenkins/p2/Jenkinsfile.cd` | manual, parameter `IMAGE_TAG` = build number of `lms2-ci` |
| `lms2-release` | `jenkins/p2/Jenkinsfile.release` | manual, after a deploy |

The images are built on the VM by `lms2-ci`, so `lms2-cd` finds them locally. No registry is needed while there is one VM.

## Everyday commands (on the VM)

```bash
docker ps --format 'table {{.Names}}\t{{.Status}}'            # what runs
docker compose -p lms-staging ps                              # one environment
curl -fsS http://localhost:18090/health && echo                # staging gateway
curl -fsS http://localhost:18100/health && echo                # prod gateway
docker compose -p lms-staging logs --tail 50 lending-c        # logs of a process (-c command, -q query)
cat deploy/p2/.staging.tag deploy/p2/.prod.tag                # tag running in each environment
deploy/p2/rollout.sh prod <previous-tag>                      # manual rollback to an older build
docker system prune -af --filter "until=72h"                  # free disk (images of old builds)
```

Stop an environment: `docker compose -p lms-staging down` (add `-v` to delete its databases).

## Start and stop (cost)

```bash
az vm start -g $RG -n ARQSOFT-ODSOFT
az vm deallocate -g $RG -n ARQSOFT-ODSOFT      # always deallocate; an OS shutdown still bills
az vm get-instance-view -g $RG -n ARQSOFT-ODSOFT --query "instanceView.statuses[1].displayStatus" -o tsv
```

After a start, Jenkins and the Project 1 services come up alone. The Project 2 containers have `restart: unless-stopped`, so they return with Docker.

## Problems

| Symptom | Check |
|---|---|
| Timeout opening Jenkins or a gateway | VM off, or your IPv4 (`curl -4 https://api.ipify.org`) is not in the NSG rules |
| `permission denied` on `/var/run/docker.sock` in a build | Jenkins was not restarted after `setup-vm-p2.sh` (`sudo systemctl restart jenkins`) |
| Services restart in a loop or are killed | Out of memory: `free -m`, `docker stats --no-stream`; check that the size is B4as_v2 |
| `rollout.sh` rolls back | `docker compose -p lms-<env> logs <service>` for the service it names |
| `!override` error from Compose | Compose older than 2.24: `docker compose version` |

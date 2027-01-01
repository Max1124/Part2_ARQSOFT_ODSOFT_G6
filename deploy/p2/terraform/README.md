# Provisioning as code (ODSOFT)

Two ways, same result. **Main route:** `deploy/p2/provision-azure.sh` (Azure CLI, idempotent: resizes the VM and opens the gateway ports) followed by `deploy/p2/setup-vm-p2.sh` on the VM. **Optional:** the Terraform below, which can rebuild the whole Azure side from nothing; it is more than the existing VM needs and has not been applied.

Terraform describes the Azure part of the pipelines: network, public IP, the firewall (NSG) with one rule for each group of ports, and the VM with its first-boot setup (`cloud-init.yaml` runs `deploy/p2/setup-vm-p2.sh`: Docker, Compose, k6). The Jenkins jobs are created by `jenkins/p2/bootstrap-jenkins.sh`.

## Use

```bash
cd deploy/p2/terraform
cat > terraform.tfvars <<'EOF'      # ignored by Git: real addresses stay out of the repository
subscription_id = "<subscription>"
allowed_cidrs   = ["<YOUR_IP>/32", "<COLLEAGUE_IP>/32"]
EOF
terraform init
terraform plan
terraform apply
```

The size is `Standard_B4as_v2` by default (variable `vm_size`). To resize later, change it and apply; Terraform stops and starts the VM.

## The VM already exists

Checked with `az` on 2026-12-31: the existing VM was built by hand in the portal and differs from this configuration (network `vnet-austriaeast-1`/`snet-austriaeast-1` in 172.16.0.0/16, NIC `arqsoft-odsoft322`, IP `ARQSOFT-ODSOFT-ip`, Ubuntu 24.04, size B2ls_v2, plus a hand-made NSG with a `GitHub-webhook` rule). Importing it would make `plan` rewrite the NSG (dropping the webhook rule) and risk replacing the VM, so **do not import it**. Use `deploy/p2/provision-azure.sh` for the existing VM (it resizes to B4as_v2, which Azure offers for this VM, and adds only the `Apps-P2` rule).

This Terraform is for a **new, separate environment** (for example a clean rebuild or a second VM). Use another `vm_name` and resource group so nothing collides with the existing resources.

Not run against Azure yet (`terraform validate` passes).

## Jenkins jobs

Not part of Terraform: `jenkins/p2/bootstrap-jenkins.sh` creates the credentials and the jobs `lms2-ci`, `lms2-cd` and `lms2-release` through the Jenkins CLI.

#!/usr/bin/env bash
# Azure side of the Project 2 pipelines with the Azure CLI (the lighter alternative to deploy/p2/terraform).
# Safe to run again. Needs `az login` (or Cloud Shell). The addresses allowed to connect are passed in, never stored in Git:
#   IPS="1.2.3.4/32 5.6.7.8/32" bash deploy/p2/provision-azure.sh
set -euo pipefail

RG="${RG:-ARQSOFT-ODSOFT_GROUP}"
VM="${VM:-ARQSOFT-ODSOFT}"
NSG="${NSG:-ARQSOFT-ODSOFT-nsg}"
SIZE="${SIZE:-Standard_B4as_v2}"
: "${IPS:?Set IPS to the allowed addresses, for example IPS=\"1.2.3.4/32 5.6.7.8/32\"}"

current=$(az vm show -g "$RG" -n "$VM" --query hardwareProfile.vmSize -o tsv)
if [ "$current" != "$SIZE" ]; then
  echo "Resizing $VM from $current to $SIZE"
  az vm deallocate -g "$RG" -n "$VM"
  # B-series v1 sizes do not support accelerated networking, which the portal enabled on the NIC
  nic=$(az vm show -g "$RG" -n "$VM" --query "networkProfile.networkInterfaces[0].id" -o tsv)
  az network nic update --ids "$nic" --accelerated-networking false >/dev/null
  az vm resize -g "$RG" -n "$VM" --size "$SIZE"
  az vm start -g "$RG" -n "$VM"
fi

# create updates the rule when it already exists
# shellcheck disable=SC2086
az network nsg rule create -g "$RG" --nsg-name "$NSG" -n Apps-P2 --priority 330 --direction Inbound --access Allow \
  --protocol Tcp --source-address-prefixes $IPS --destination-port-ranges 18090 18100 >/dev/null

az vm show -g "$RG" -n "$VM" --query hardwareProfile.vmSize -o tsv
echo "Next: ssh to the VM and run: sudo bash deploy/p2/setup-vm-p2.sh"

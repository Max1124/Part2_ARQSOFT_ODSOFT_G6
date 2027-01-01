#!/usr/bin/env bash
# One-time VM set-up for the Project 2 pipelines (Docker, k6, folders). Run as root on the Ubuntu 24.04 VM:
#   sudo bash deploy/p2/setup-vm-p2.sh
# Safe to run again. Does not touch the Project 1 setup (deploy/setup-vm.sh).
set -euo pipefail

if [ "$(id -u)" -ne 0 ]; then
  echo "Run as root (sudo)." >&2
  exit 1
fi

if ! command -v docker >/dev/null; then
  apt-get update
  apt-get install -y ca-certificates curl gnupg
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" > /etc/apt/sources.list.d/docker.list
  apt-get update
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi

if ! command -v k6 >/dev/null; then
  curl -fsSL https://dl.k6.io/key.gpg | gpg --dearmor -o /etc/apt/keyrings/k6.gpg
  echo "deb [signed-by=/etc/apt/keyrings/k6.gpg] https://dl.k6.io/deb stable main" > /etc/apt/sources.list.d/k6.list
  apt-get update
  apt-get install -y k6
fi

[ -n "${SUDO_USER:-}" ] && usermod -aG docker "$SUDO_USER"   # log in again to apply
# Jenkins runs docker, docker compose and k6; it needs the docker group. Restart Jenkins to apply.
if id jenkins >/dev/null 2>&1; then
  usermod -aG docker jenkins
  systemctl restart jenkins || true
fi

docker --version
docker compose version
k6 version
echo "Done. Staging answers on 18090 and prod on 18100 (gateway only) after the first deploy."

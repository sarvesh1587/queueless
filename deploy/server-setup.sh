#!/bin/sh
# Runs once, as root, when the server starts for the first time (EC2 user data).
set -eu

# 2 GB of memory is enough to run the application, but building it needs more for a few minutes.
fallocate -l 3G /swapfile
chmod 600 /swapfile
mkswap /swapfile
swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
echo 'vm.swappiness=10' > /etc/sysctl.d/90-queueless.conf
sysctl -p /etc/sysctl.d/90-queueless.conf

# Without a limit, container logs would slowly fill the disk.
mkdir -p /etc/docker
echo '{ "log-driver": "json-file", "log-opts": { "max-size": "10m", "max-file": "3" } }' > /etc/docker/daemon.json

apt-get update
DEBIAN_FRONTEND=noninteractive apt-get install -y docker.io docker-compose-v2 docker-buildx

install -d -m 700 /opt/queueless /opt/queueless/releases /opt/queueless/backups
touch /opt/queueless/setup-finished

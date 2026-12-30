#!/usr/bin/env bash
# Puts QueueLess on one EC2 server. Made for AWS CloudShell, which is already signed in, so no access key is needed.
set -euo pipefail
cd "$(dirname "$0")/.."

region=${QUEUELESS_REGION:-ap-south-1}   # Mumbai
type=${QUEUELESS_INSTANCE_TYPE:-t3.small}
name=queueless
state=${QUEUELESS_STATE:-$HOME/.queueless}
export AWS_PAGER=""

usage() {
  cat <<'TEXT'
Usage: deploy/aws.sh <command>
  check           Show the account plan and the credits left. Changes nothing.
  create          Create the server, its fixed address and its firewall.
  deploy <host>   Build and start the current commit, reachable at https://<host>.
  status          Show the server, its address and the credits left.
  logins          Show the demo and admin sign-ins.
  stop | start    Switch the server off and on. Data and address stay.
  delete          Delete the server, all its data and its address.
TEXT
}
die() { echo "$*" >&2; exit 1; }
ec2() { aws ec2 --region "$region" --output text "$@"; }
# The command line prints "None" for a missing value.
some() { [ -n "$1" ] && [ "$1" != None ]; }

show_plan() {
  aws freetier get-account-plan-state --region us-east-1 --output text \
    --query '[accountPlanType, accountPlanStatus, accountPlanRemainingCredits.amount, accountPlanExpirationDate]'
}
require_free_plan() {
  local plan kind status credits ends
  plan=$(show_plan) || die "Could not read the account plan, so nothing was created."
  read -r kind status credits ends <<< "$plan"
  echo "Account plan: $kind ($status). Credits left: \$$credits. Ends: $ends"
  if [ "$kind" != FREE ] && [ "${QUEUELESS_ALLOW_PAID:-}" != yes ]; then
    die "This account is not on the Free plan, so AWS can charge real money. Nothing was created."
  fi
}

find_instance() {
  ec2 describe-instances --query 'Reservations[].Instances[].InstanceId | [0]' \
    --filters "Name=tag:Project,Values=$name" "Name=instance-state-name,Values=pending,running,stopping,stopped"
}
need_instance() {
  id=$(find_instance)
  some "$id" || die "There is no server yet. Run: deploy/aws.sh create"
}
find_address() { ec2 describe-addresses --filters "Name=tag:Project,Values=$name" --query "Addresses[0].$1"; }
find_group() { ec2 describe-security-groups --filters "Name=tag:Project,Values=$name" --query 'SecurityGroups[0].GroupId'; }
tags() { echo "ResourceType=$1,Tags=[{Key=Name,Value=$name},{Key=Project,Value=$name}]"; }

create() {
  require_free_plan
  local id group address image credit=()
  id=$(find_instance)
  if ! some "$id"; then
    group=$(find_group)
    if ! some "$group"; then
      group=$(ec2 create-security-group --group-name "$name" --description "QueueLess web server" \
        --tag-specifications "$(tags security-group)" --query GroupId)
    fi
    # Only the website is open to everyone. SSH opens for a moment during a deployment, for one address.
    for port in 80 443; do
      if ! some "$(ec2 describe-security-groups --group-ids "$group" \
          --query "SecurityGroups[0].IpPermissions[?FromPort==\`$port\`] | [0].FromPort")"; then
        ec2 authorize-security-group-ingress --group-id "$group" --protocol tcp --port "$port" --cidr 0.0.0.0/0 > /dev/null
      fi
    done
    image=$(aws ssm get-parameter --region "$region" --output text --query Parameter.Value \
      --name /aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id)
    # Standard: when the burst allowance is used up the server gets slower. The default would spend extra credits.
    case "$type" in t*) credit=(--credit-specification CpuCredits=standard) ;; esac
    id=$(ec2 run-instances --image-id "$image" --instance-type "$type" --security-group-ids "$group" \
      --user-data file://deploy/server-setup.sh "${credit[@]}" \
      --metadata-options HttpTokens=required,HttpPutResponseHopLimit=1,HttpEndpoint=enabled \
      --block-device-mappings 'DeviceName=/dev/sda1,Ebs={VolumeSize=20,VolumeType=gp3,Encrypted=true,DeleteOnTermination=true}' \
      --tag-specifications "$(tags instance)" "$(tags volume)" --query 'Instances[0].InstanceId')
    echo "Created server $id ($type)"
  fi
  ec2 wait instance-running --instance-ids "$id"
  address=$(find_address AllocationId)
  if ! some "$address"; then
    address=$(ec2 allocate-address --domain vpc --tag-specifications "$(tags elastic-ip)" --query AllocationId)
  fi
  ec2 associate-address --instance-id "$id" --allocation-id "$address" > /dev/null
  echo "The server's address is $(find_address PublicIp)"
  echo "Point your host name to this address, then run: deploy/aws.sh deploy <host name>"
}

# Lets this computer in over SSH for as long as the script runs. The key works for one minute, for one new connection.
connect() {
  local me status
  need_instance
  status=$(ec2 describe-instances --instance-ids "$id" --query 'Reservations[0].Instances[0].State.Name')
  [ "$status" = running ] || die "The server is $status. Run: deploy/aws.sh start"
  ip=$(find_address PublicIp)
  group=$(find_group)
  me=$(curl -fsS https://checkip.amazonaws.com)
  mkdir -p "$state" && chmod 700 "$state"
  [ -e "$state/key" ] || ssh-keygen -q -t ed25519 -N '' -f "$state/key"
  trap disconnect EXIT
  rule=$(ec2 authorize-security-group-ingress --group-id "$group" --protocol tcp --port 22 --cidr "$me/32" \
    --query 'SecurityGroupRules[0].SecurityGroupRuleId')
  ssh_options=(-i "$state/key" -o ControlPath="$state/%C" -o UserKnownHostsFile="$state/known_hosts-$id"
    -o StrictHostKeyChecking=accept-new -o ConnectTimeout=10 -o ServerAliveInterval=30)
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do
    aws ec2-instance-connect send-ssh-public-key --region "$region" --instance-id "$id" \
      --instance-os-user ubuntu --ssh-public-key "file://$state/key.pub" > /dev/null
    if ssh "${ssh_options[@]}" -o ControlMaster=yes -o ControlPersist=yes "ubuntu@$ip" true 2> "$state/ssh-error"; then
      return
    fi
    sleep 10
  done
  cat "$state/ssh-error" >&2
  die "The server does not accept a connection."
}
disconnect() {
  if [ -n "${ip:-}" ]; then ssh "${ssh_options[@]}" -O exit "ubuntu@$ip" 2> /dev/null || true; fi
  if [ -n "${rule:-}" ]; then
    ec2 revoke-security-group-ingress --group-id "$group" --security-group-rule-ids "$rule" > /dev/null
  fi
}
remote() { ssh "${ssh_options[@]}" "ubuntu@$ip" "$@"; }

deploy() {
  local host=${1:-} release found
  [[ "$host" =~ ^[a-z0-9-]+(\.[a-z0-9-]+)+$ ]] || die "Give the host name, for example: deploy/aws.sh deploy queueless-demo.duckdns.org"
  need_instance
  found=$(getent ahostsv4 "$host" | awk 'NR == 1 { print $1 }' || true)
  [ "$found" = "$(find_address PublicIp)" ] ||
    die "$host points to ${found:-nothing}, but the server is $(find_address PublicIp). Correct that first, or wait a few minutes."
  connect
  echo "Waiting until the server has finished setting itself up"
  remote 'cloud-init status --wait > /dev/null; sudo test -e /opt/queueless/setup-finished' ||
    die "The first set-up of the server failed. See /var/log/cloud-init-output.log on the server."
  release=/opt/queueless/releases/$(git rev-parse --short=12 HEAD)
  git archive --format=tar HEAD | remote "sudo mkdir -p $release && sudo tar -x -C $release"
  remote "sudo sh $release/deploy/server-deploy.sh $host"
  # Earlier releases are only source code. The last three are enough to look something up.
  remote "sudo touch $release && sudo sh -c 'ls -1dt /opt/queueless/releases/* | tail -n +4 | xargs -r rm -rf'"
}

logins() {
  connect
  remote "sudo grep -E '^(PUBLIC_URL|SAMPLE_DATA_PASSWORD|BOOTSTRAP_ADMIN_EMAIL|BOOTSTRAP_ADMIN_PASSWORD)=' /opt/queueless/.env"
  echo "Give interviewers only SAMPLE_DATA_PASSWORD. The accounts are listed in README.md."
}

status() {
  echo "Account plan, status, credits left, end: $(show_plan)"
  need_instance
  ec2 describe-instances --instance-ids "$id" \
    --query 'Reservations[0].Instances[0].[InstanceId, InstanceType, State.Name, PublicIpAddress]'
}

delete() {
  local id address group answer
  id=$(find_instance)
  read -r -p "This deletes the QueueLess server and all its data for good. Type delete to go on: " answer
  [ "$answer" = delete ] || die "Nothing was deleted."
  if some "$id"; then
    ec2 terminate-instances --instance-ids "$id" > /dev/null
    ec2 wait instance-terminated --instance-ids "$id"
  fi
  address=$(find_address AllocationId)
  if some "$address"; then ec2 release-address --allocation-id "$address"; fi
  group=$(find_group)
  if some "$group"; then ec2 delete-security-group --group-id "$group" > /dev/null; fi
  echo "The server, its disk, its address and its firewall are deleted."
}

case "${1:-}" in
  check) require_free_plan ;;
  create) create ;;
  deploy) deploy "${2:-}" ;;
  status) status ;;
  logins) logins ;;
  stop) need_instance; ec2 stop-instances --instance-ids "$id" > /dev/null; echo "The server is switching off." ;;
  start) need_instance; ec2 start-instances --instance-ids "$id" > /dev/null
    ec2 wait instance-running --instance-ids "$id"; echo "The server is on. The site needs about two more minutes." ;;
  delete) delete ;;
  *) usage; exit 1 ;;
esac

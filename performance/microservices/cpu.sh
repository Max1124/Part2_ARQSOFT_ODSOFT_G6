#!/bin/sh
# One CPU limit for all the containers of the group (cgroup_parent). Runs in a privileged container.
#   cpu.sh 2   sets the limit to 2 CPUs
#   cpu.sh none   removes the limit
#   cpu.sh     prints the seconds of CPU that the group used until now
group=$(find /sys/fs/cgroup -type d -name lmstest.slice | while read -r dir; do
  if [ -f "$dir/cpu.max" ] || [ -f "$dir/cpu.cfs_quota_us" ]; then echo "$dir"; fi; done | head -n 1)
[ -z "$group" ] && [ "$1" = none ] && exit 0
[ -n "$group" ] || { echo "The group of containers was not found" >&2; exit 1; }
if [ -f "$group/cpu.max" ]; then limit="$group/cpu.max"; else limit="$group/cpu.cfs_quota_us"; fi
if [ "$1" = none ]; then
  case "$limit" in *cpu.max) echo 'max 100000' ;; *) echo -1 ;; esac > "$limit"
elif [ -n "$1" ]; then
  echo "$(($1 * 100000))" > "$limit"
  case "$(cat "$limit")" in
    "$(($1 * 100000))"*) echo "Limit of $1 CPUs applied" ;;
    *) echo "The CPU limit was not applied" >&2; exit 1 ;;
  esac
elif [ -f "$group/cpu.stat" ] && grep -q usage_usec "$group/cpu.stat"; then
  awk '$1 == "usage_usec" { printf "%.1f\n", $2 / 1000000 }' "$group/cpu.stat"
else
  awk '{ printf "%.1f\n", $1 / 1000000000 }' "$group/cpuacct.usage"
fi

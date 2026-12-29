#!/bin/bash
# What systemd does on a real server: sshd with the one key, and dockerd.
set -u
printf '%s\n' "$NMOX_LIVE_KEY" > /root/.ssh/authorized_keys
chmod 600 /root/.ssh/authorized_keys
# a daemon inside a container on cgroup v2: the processes here move down a
# level, or no container can be given a group beside them
if [ -f /sys/fs/cgroup/cgroup.controllers ]; then
  mkdir -p /sys/fs/cgroup/init
  while read -r pid; do echo "$pid" > /sys/fs/cgroup/init/cgroup.procs; done < /sys/fs/cgroup/cgroup.procs 2>/dev/null
  sed -e 's/ / +/g' -e 's/^/+/' < /sys/fs/cgroup/cgroup.controllers > /sys/fs/cgroup/cgroup.subtree_control
fi
/usr/sbin/sshd -e
exec dockerd

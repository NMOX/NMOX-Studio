# The server the live lane deploys to: Ubuntu with what the Hub's own
# first-boot configuration installs (CloudInit.USER_DATA: docker.io, mosh,
# curl) and an sshd that takes one key. LiveLaneGateTest holds the two lists
# together. It runs its own docker daemon, so what is deployed to it never
# meets the daemon of the machine underneath.
FROM ubuntu:24.04
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends mosh docker.io curl openssh-server iptables ca-certificates procps \
 && rm -rf /var/lib/apt/lists/* \
 && mkdir -p /run/sshd /root/.ssh && chmod 700 /root/.ssh
COPY start.sh /start.sh
EXPOSE 22 8081
CMD ["/bin/bash", "/start.sh"]

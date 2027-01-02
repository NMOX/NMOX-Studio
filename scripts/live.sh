#!/bin/bash
# The live lane (architecture plan 3.24, B7): the tests that need a REAL
# counterpart, run against one. A database, an identity provider and a server
# with its own docker are started as containers, the product's own classes talk
# to them, and the containers are taken away again.
#
# Usage:
#   scripts/live.sh names          the counterparts, one a line
#   scripts/live.sh <name>         one of them: started, asked, removed
#
# Every counterpart is asked TWICE. The second time the credential is wrong,
# and the test class must then fail, with the words that counterpart uses for
# it in the report. A lane that cannot fail proves nothing, and one that fails for another
# reason (no server, no compiler) proves as little.
#
# One verdict line each, and exit 0 only for this shape of it:
#   LIVE <name>: server=<version> tests=N failures=0 errors=0 skipped=0 wrong-credential=refused seconds=N
#
# What it removes is what it made: containers and images with this run's own
# label. It never prunes. Ports are free ones on 127.0.0.1. Without a daemon it
# says so and exits 3, so a machine without Docker cannot report a proof.
#
# It pulls images from Docker Hub, quay.io and ghcr.io, and a small model for each
# model server, which is why it is meant for the
# Live workflow's runner (.github/workflows/live.yml) and asks nobody else to.
# There is no cloud in it: creating a server at a provider bills somebody, is
# not done here, and stays "never run" in the ledger (141).
set -u

# name | image | port in the container | module | test class | its system property | what a wrong credential is told
TABLE='
postgres-16 | postgres:16-alpine | 5432 | dbstudio | PostgresLiveTest | nmox.pg.live | password authentication failed
postgres-17 | postgres:17-alpine | 5432 | dbstudio | PostgresLiveTest | nmox.pg.live | password authentication failed
postgres-18 | postgres:18-alpine | 5432 | dbstudio | PostgresLiveTest | nmox.pg.live | password authentication failed
postgres-19 | postgres:19-alpine | 5432 | dbstudio | PostgresLiveTest | nmox.pg.live | password authentication failed
mysql-8.4 | mysql:8.4 | 3306 | dbstudio | MySqlLiveTest | nmox.mysql.live | Access denied for user
mysql-9 | mysql:9 | 3306 | dbstudio | MySqlLiveTest | nmox.mysql.live | Access denied for user
mariadb-11 | mariadb:11 | 3306 | dbstudio | MariaDbLiveTest | nmox.maria.live | Access denied for user
mariadb-12 | mariadb:12 | 3306 | dbstudio | MariaDbLiveTest | nmox.maria.live | Access denied for user
mariadb-13 | mariadb:13 | 3306 | dbstudio | MariaDbLiveTest | nmox.maria.live | Access denied for user
mongo-7 | mongo:7.0 | 27017 | dbstudio | MongoLiveCursorTest | nmox.mongo.live | Authentication failed
mongo-8 | mongo:8 | 27017 | dbstudio | MongoLiveCursorTest | nmox.mongo.live | Authentication failed
mongo-9 | mongo:9 | 27017 | dbstudio | MongoLiveCursorTest | nmox.mongo.live | Authentication failed
couchdb-3 | couchdb:3 | 5984 | dbstudio | CouchLiveTest | nmox.couch.live | Name or password is incorrect
keycloak-26 | quay.io/keycloak/keycloak:26.8 | 8080 | apiclient | KeycloakLiveTest | nmox.oidc.live | unauthorized_client
ollama | ollama/ollama:latest | 11434 | rack | KvasirLocalLiveTest | nmox.model.live | The server said: model
llama-server | ghcr.io/ggml-org/llama.cpp:server | 8080 | rack | KvasirLocalLiveTest | nmox.model.live | Invalid API Key
server | scripts/live/server | 22 | infra | OpsHubLiveTest | nmox.ssh.live | Permission denied
'

cd "$(dirname "$0")/.." || exit 2
names() { printf '%s\n' "$TABLE" | awk -F' [|] ' 'NF == 7 { print $1 }'; }
[ $# -eq 1 ] || { echo "usage: scripts/live.sh names | <name>"; exit 2; }
[ "$1" = names ] && { names; exit 0; }
NAME=$1
ROW=$(printf '%s\n' "$TABLE" | awk -F' [|] ' -v n="$NAME" 'NF == 7 && $1 == n')
[ -n "$ROW" ] || { echo "no counterpart is called $NAME; there are: $(names | tr '\n' ' ')"; exit 2; }
field() { printf '%s\n' "$ROW" | awk -F' [|] ' -v i="$1" '{ print $i }'; }
IMAGE=$(field 2); PORT=$(field 3); MODULE=$(field 4); TEST=$(field 5); PROPERTY=$(field 6); REFUSED=$(field 7)

docker info >/dev/null 2>&1 || { echo "NO-DAEMON: docker does not answer here, so nothing was proven"; exit 3; }

BEGAN=$(date +%s)
RUN="$NAME-$$-$BEGAN"
LABEL="org.nmox.live=$RUN"
WORK=$(mktemp -d "${TMPDIR:-/tmp}/nmox-live.XXXXXX") || exit 2
clean() {
  ours=$(docker ps -aq --filter "label=$LABEL"); [ -z "$ours" ] || docker rm -fv $ours >/dev/null
  built=$(docker images -q --filter "label=$LABEL"); [ -z "$built" ] || docker rmi -f $built >/dev/null
  rm -rf "$WORK"
}
trap clean EXIT
trap 'exit 130' INT TERM

random() { od -An -N 16 -tx1 /dev/urandom | tr -d ' \n'; }
started() { docker run -d --label "$LABEL" -p "127.0.0.1::$PORT" "$@"; }
# the credentials: made here, for one container on this machine that is gone in some minutes
umask 077
random > "$WORK/right"; random > "$WORK/wrong"
SECRET=$(cat "$WORK/right")
RIGHT="-Dnmox.live.passwordFile=$WORK/right"
WRONG="-Dnmox.live.passwordFile=$WORK/wrong"
MORE=""

case "$NAME" in
  postgres-*)
    ID=$(POSTGRES_PASSWORD=$SECRET started -e POSTGRES_PASSWORD "$IMAGE") || exit 1
    # over TCP: the server that sets the database up listens on its socket only
    ready() { docker exec "$ID" pg_isready -q -h 127.0.0.1 -U postgres; }
    version() { docker exec "$ID" postgres --version | awk '{ print $3 }'; } ;;
  mysql-*)
    ID=$(MYSQL_ROOT_PASSWORD=$SECRET started -e MYSQL_ROOT_PASSWORD -e MYSQL_DATABASE=nmox_live "$IMAGE") || exit 1
    ready() { docker exec "$ID" sh -c 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysql -h 127.0.0.1 --protocol=tcp -uroot -e "SELECT 1"'; }
    version() { docker exec "$ID" mysqld --version | sed 's/.* Ver \([^ ]*\).*/\1/'; } ;;
  mariadb-*)
    ID=$(MARIADB_ROOT_PASSWORD=$SECRET started -e MARIADB_ROOT_PASSWORD -e MARIADB_DATABASE=nmox_live "$IMAGE") || exit 1
    ready() { docker exec "$ID" sh -c 'MYSQL_PWD=$MARIADB_ROOT_PASSWORD mariadb -h 127.0.0.1 --protocol=tcp -uroot -e "SELECT 1"'; }
    version() { docker exec "$ID" mariadbd --version | sed 's/.* Ver \([^ ]*\).*/\1/'; } ;;
  mongo-*)
    ID=$(MONGO_INITDB_ROOT_PASSWORD=$SECRET started -e MONGO_INITDB_ROOT_USERNAME=root -e MONGO_INITDB_ROOT_PASSWORD "$IMAGE") || exit 1
    # the server that sets the first user up listens on the loopback only; this asks for the one that stays
    ready() { docker exec "$ID" sh -c 'mongosh --quiet --host "$(hostname)" --eval "db.getSiblingDB(\"admin\").auth(\"root\", process.env.MONGO_INITDB_ROOT_PASSWORD)"'; }
    version() { docker exec "$ID" mongod --version | sed -n 's/^db version v//p'; } ;;
  couchdb-*)
    ID=$(COUCHDB_PASSWORD=$SECRET started -e COUCHDB_USER=root -e COUCHDB_PASSWORD "$IMAGE") || exit 1
    ready() { curl -fsS -m 5 "http://$AT/_up"; }
    version() { curl -fsS -m 5 "http://$AT/" | sed 's/.*"version":"\([^"]*\)".*/\1/'; } ;;
  keycloak-*)
    # the second line is the person's own password, the same in both files: only the app's secret is wrong
    PERSON=$(random)
    printf '\n%s\n' "$PERSON" | tee -a "$WORK/right" >> "$WORK/wrong"
    printf 's/@SECRET@/%s/\ns/@PERSON@/%s/\n' "$SECRET" "$PERSON" > "$WORK/fill" # not on sed's command line
    sed -f "$WORK/fill" scripts/live/keycloak-realm.json > "$WORK/realm.json"
    chmod 755 "$WORK"; chmod 644 "$WORK/realm.json" # another user reads it in the container
    ID=$(started -v "$WORK/realm.json:/opt/keycloak/data/import/realm.json:ro" "$IMAGE" start-dev --import-realm) || exit 1
    ready() { curl -fsS -m 5 "http://$AT/realms/nmox/.well-known/openid-configuration"; }
    version() { docker image inspect --format '{{index .Config.Labels "org.opencontainers.image.version"}}' "$IMAGE"; } ;;
  ollama)
    # it knows no key: what a person gets wrong here is the model's name, so that is the wrong credential
    ID=$(started "$IMAGE") || exit 1
    printf '%s\n' smollm2:135m > "$WORK/right"
    RIGHT="-Dnmox.live.modelFile=$WORK/right"
    WRONG="-Dnmox.live.modelFile=$WORK/wrong"
    ready() { docker exec "$ID" ollama pull smollm2:135m; }
    version() { docker exec "$ID" ollama --version | awk '{ print $NF }'; } ;;
  llama-server)
    ID=$(LLAMA_API_KEY=$SECRET started -e LLAMA_API_KEY "$IMAGE" --host 0.0.0.0 --port "$PORT" -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M) || exit 1
    MORE="-Dnmox.live.model=smollm2"
    ready() { curl -fsS -m 5 "http://$AT/health"; }
    # its words for its version have changed once (2027-01-01), so they stand in the log as they were said
    version() {
      said=$(docker exec "$ID" /app/llama-server --version 2>&1); echo "--version said: $said" >&2
      echo "$said" | sed -n 's/^version: *//p' | tr -d '(),' | tr ' ' '-'
    } ;;
  server)
    ssh-keygen -q -t ed25519 -N '' -C nmox-live -f "$WORK/key" || exit 1
    ssh-keygen -q -t ed25519 -N '' -C nmox-live -f "$WORK/other" || exit 1
    docker build -q --label "$LABEL" -t "nmox-live-server:$RUN" "$IMAGE" || exit 1
    # privileged: it runs a docker of its own, as a server does; its store is a volume that goes with it
    ID=$(NMOX_LIVE_KEY=$(cat "$WORK/key.pub") started --privileged -v /var/lib/docker -p 127.0.0.1::8081 -e NMOX_LIVE_KEY "nmox-live-server:$RUN") || exit 1
    RIGHT="-Dnmox.live.keyFile=$WORK/key"
    WRONG="-Dnmox.live.keyFile=$WORK/other"
    MORE="-Dnmox.ssh.live.web=$(docker port "$ID" 8081/tcp | head -1)"
    ready() { docker exec "$ID" sh -c 'docker info && pgrep sshd'; }
    version() { docker exec "$ID" docker version --format '{{.Server.Version}}'; } ;;
esac
AT=$(docker port "$ID" "$PORT/tcp" | head -1)

# three answers in a row: the images of the databases answer once while they set up, and start again
well=0
for _ in $(seq 120); do
  if ready >/dev/null 2>&1; then well=$((well + 1)); else well=0; fi
  [ "$well" -ge 3 ] && break
  sleep 1
done
if [ "$well" -lt 3 ]; then
  docker logs --tail 60 "$ID"
  echo "LIVE $NAME: server=never-ready"
  exit 1
fi
SERVER=$(version | head -1)
[ -n "$SERVER" ] || { echo "LIVE $NAME: server=unknown"; exit 1; }
echo "$NAME is $IMAGE, version $SERVER, at $AT"

# ask <file for the output> <credential>: the tests, and their count out of surefire's own report
ask() {
  rm -f "$MODULE"/target/surefire-reports/TEST-*."$TEST".xml
  mvn -B -ntp -pl "$MODULE" -am test -Dtest="$TEST" -Dsurefire.failIfNoSpecifiedTests=false \
    -Dspotbugs.skip=true -Djacoco.skip=true -D"$PROPERTY=$AT" "$2" $MORE > "$1" 2>&1
  EXIT=$?
  REPORT=$(ls "$MODULE"/target/surefire-reports/TEST-*."$TEST".xml 2>/dev/null | head -1)
  SUITE=$([ -z "$REPORT" ] || grep -m 1 '<testsuite ' "$REPORT")
  TESTS=$(count tests); FAILURES=$(count failures); ERRORS=$(count errors); SKIPPED=$(count skipped)
}
# what each failed test said, whole, without the way it got there
failed() { sed -n '/<<< \(FAILURE\|ERROR\)!/,/^\[INFO\] Results:/p' "$1" | grep -avE '^[[:space:]]+at |^\[live\]|^$' | cut -c1-2000 | head -150; }
count() { n=$(printf '%s' "$SUITE" | sed -n "s/.* $1=\"\([0-9]*\)\".*/\1/p"); echo "${n:-none}"; }

ask "$WORK/right.log" "$RIGHT"
grep -aE '^\[live\]|Tests run:' "$WORK/right.log" | head -200
VERDICT="tests=$TESTS failures=$FAILURES errors=$ERRORS skipped=$SKIPPED"
GOOD=no
[ "$EXIT" -eq 0 ] && [ "$TESTS" != none ] && [ "$TESTS" -gt 0 ] && [ "$FAILURES$ERRORS$SKIPPED" = 000 ] && GOOD=yes
if [ "$GOOD" = no ]; then
  if [ "$TESTS" = none ]; then tail -60 "$WORK/right.log"; else failed "$WORK/right.log"; fi
  docker logs --tail 40 "$ID" 2>&1 | sed 's/^/  server | /'
fi

ask "$WORK/wrong.log" "$WRONG"
WRONGLY=accepted
if [ "$TESTS" = none ]; then
  WRONGLY=not-asked
elif [ $((FAILURES + ERRORS)) -gt 0 ]; then
  grep -aqF "$REFUSED" "$REPORT" && WRONGLY=refused || WRONGLY=failed-otherwise
fi
if [ "$WRONGLY" != refused ]; then
  if [ "$TESTS" = none ]; then tail -40 "$WORK/wrong.log"; else failed "$WORK/wrong.log"; fi
fi

echo "LIVE $NAME: server=$SERVER $VERDICT wrong-credential=$WRONGLY seconds=$(($(date +%s) - BEGAN))"
[ "$GOOD" = yes ] && [ "$WRONGLY" = refused ]

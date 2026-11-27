#!/usr/bin/env bash
#
# Starts the K-Stay licence and backup service.
#
# Copy this next to the jar and the .env, and run it from anywhere:
#
#   /home/ubuntu/hotelbook/run.sh
#
# It changes into its own directory first. That one line is the difference
# between a working service and a baffling one: the application reads .env from
# the process working directory, and a missing .env is not an error — it just
# comes up with no admin key (every /api/v1/admin/** call answers 401) and no
# database URL (an H2 file appears under wherever you happened to be).

set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$APP_DIR"

# Beside the script first, then a built checkout's target/ — so this also
# works if you drop it into backend/ without assembling a deploy directory.
find_jar() {
  local dir
  for dir in . target; do
    ls -1 "$dir"/hotelbook-backend-*.jar 2>/dev/null | tail -1 && return 0
  done
  return 0
}

JAR="${JAR:-$(find_jar)}"

# PostgreSQL refuses the legacy zone id some JVMs report for India, and the
# failure looks like a database outage rather than a clock setting.
export TZ="${TZ:-Asia/Kolkata}"

die() { printf '%s\n' "$*" >&2; exit 1; }

command -v java >/dev/null 2>&1 || die "java is not on PATH"
if [ -z "$JAR" ]; then
  die "no hotelbook-backend-*.jar in $APP_DIR or $APP_DIR/target

This script runs from its own directory, so it expects to sit beside the jar
and the .env, like this:

  /home/ubuntu/hotelbook/
    hotelbook-backend-1.0.0.jar
    run.sh
    .env

Copying it into the repo's deploy/ folder will not work: the jar is in
target/ and the .env is a directory above. Either assemble the layout above,
or copy this script into backend/ where the .env already is."
fi
[ -f "$JAR" ] || die "jar not found: $APP_DIR/$JAR"

if [ ! -f .env ]; then
  echo "warning: no .env in $APP_DIR" >&2
  if [ -z "${ADMIN_API_KEY:-}" ]; then
    echo "warning: ADMIN_API_KEY is not set either, so administration will" >&2
    echo "         answer 401 to every request, including yours." >&2
  fi
fi

echo "starting $JAR from $APP_DIR"

# exec, so the JVM replaces this shell: signals reach Java directly and Ctrl-C
# or a process manager stops the service rather than orphaning it.
exec java -jar "$JAR" "$@"

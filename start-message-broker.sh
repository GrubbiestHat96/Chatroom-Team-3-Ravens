#!/usr/bin/env bash

set -Eeuo pipefail

usage() {
    cat <<'EOF'
Usage: bash ./start-message-broker.sh [KAFKA_HOME]

Starts the Kafka message broker used by Ravens Chat. You can pass the Kafka
installation folder, set KAFKA_HOME, or put kafka-server-start.sh on PATH.

Optional environment variable:
  KAFKA_CONFIG  Path to Kafka's server.properties file.
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
    usage
    exit 0
fi

if [[ $# -gt 1 ]]; then
    usage >&2
    exit 2
fi

kafka_home="${1:-${KAFKA_HOME:-}}"

if [[ -n "$kafka_home" ]] && command -v cygpath >/dev/null 2>&1; then
    kafka_home="$(cygpath -u "$kafka_home")"
fi

if [[ -z "$kafka_home" ]] && command -v kafka-server-start.sh >/dev/null 2>&1; then
    kafka_start_on_path="$(command -v kafka-server-start.sh)"
    kafka_home="$(cd "$(dirname "$kafka_start_on_path")/.." && pwd -P)"
fi

if [[ -z "$kafka_home" ]]; then
    cat >&2 <<'EOF'
Kafka was not found.

Download and extract Apache Kafka 4.1.2, then either:
  bash ./start-message-broker.sh /path/to/kafka_2.13-4.1.2

or:
  export KAFKA_HOME=/path/to/kafka_2.13-4.1.2
  bash ./start-message-broker.sh
EOF
    exit 1
fi

requested_kafka_home="$kafka_home"
kafka_home="$(cd "$requested_kafka_home" 2>/dev/null && pwd -P)" || {
    echo "Kafka folder does not exist: $requested_kafka_home" >&2
    exit 1
}

storage="$kafka_home/bin/kafka-storage.sh"
server_start="$kafka_home/bin/kafka-server-start.sh"
config="${KAFKA_CONFIG:-$kafka_home/config/server.properties}"

for required_file in "$storage" "$server_start" "$config"; do
    if [[ ! -f "$required_file" ]]; then
        echo "Required Kafka file was not found: $required_file" >&2
        exit 1
    fi
done

if ! command -v java >/dev/null 2>&1; then
    echo "Java is required but was not found on PATH." >&2
    exit 1
fi

if storage_info="$("$storage" info -c "$config")"; then
    echo "Using existing Kafka storage."
else
    
    if [[ "$storage_info" == *"Found metadata:"* ]] || ! awk '
        /^Found problems?:\r?$/ { in_problems = 1; next }
        in_problems && /^  / {
            if ($0 ~ / (does not exist|is not formatted\.)\r?$/) fresh = 1
            else invalid = 1
        }
        END { exit !(fresh && !invalid) }
    ' <<< "$storage_info"; then
        printf 'Could not verify Kafka storage:\n%s\n' "$storage_info" >&2
        exit 1
    fi

    echo "Preparing Kafka storage..."
    cluster_id="$("$storage" random-uuid)"
    "$storage" format --standalone --ignore-formatted -t "$cluster_id" -c "$config"
fi

echo "Starting Kafka with $config"
echo "Keep this terminal open. Press Ctrl+C to stop the broker."
exec "$server_start" "$config"

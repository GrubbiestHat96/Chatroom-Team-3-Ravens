#!/usr/bin/env bash

set -Eeuo pipefail

usage() {
    cat <<'EOF'
Usage:
  bash ./start-chatroom.sh --host [PORT] [KAFKA_BROKER]
  bash ./start-chatroom.sh [SERVER_ADDRESS] [PORT]

Examples:
  ./start-chatroom.sh
  bash ./start-chatroom.sh --host
  bash ./start-chatroom.sh --host 5001 localhost:9092
  bash ./start-chatroom.sh 192.168.1.25 5001

The host form starts the chat server and then opens a local chat client.
The participant form opens a client connected to the host. With no arguments,
the client connects to 172.31.11.172:5001.

Add --no-build immediately after the script name to reuse the existing JAR.
EOF
}

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
jar="$script_dir/target/chatroom-1.0-SNAPSHOT.jar"
dependencies="$script_dir/target/dependency"
build=true
host=false

while [[ $# -gt 0 ]]; do
    case "$1" in
        -h|--help)
            usage
            exit 0
            ;;
        --no-build)
            build=false
            shift
            ;;
        --host)
            host=true
            shift
            break
            ;;
        --)
            shift
            break
            ;;
        -*)
            echo "Unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
        *)
            break
            ;;
    esac
done

if ! command -v java >/dev/null 2>&1; then
    echo "Java 25 or newer is required but was not found on PATH." >&2
    exit 1
fi

if [[ "$build" == true ]]; then
    if ! command -v mvn >/dev/null 2>&1; then
        echo "Apache Maven is required to build the project but was not found on PATH." >&2
        echo "Install Maven, or use --no-build if the project has already been built." >&2
        exit 1
    fi
    echo "Building Ravens Chat..."
    mvn -f "$script_dir/pom.xml" package dependency:copy-dependencies -DincludeScope=runtime
fi

if [[ ! -f "$jar" ]]; then
    echo "Chat JAR was not found: $jar" >&2
    echo "Run this script without --no-build first." >&2
    exit 1
fi

valid_port() {
    [[ "$1" =~ ^[0-9]+$ ]] && (( 1 <= 10#$1 && 10#$1 <= 65535 ))
}

if [[ "$host" == true ]]; then
    if [[ $# -gt 2 ]]; then
        usage >&2
        exit 2
    fi

    port="${1:-5001}"
    broker="${2:-localhost:9092}"
    if ! valid_port "$port"; then
        echo "Invalid chat port: $port" >&2
        exit 2
    fi
    if [[ ! -d "$dependencies" ]]; then
        echo "Runtime dependencies were not found: $dependencies" >&2
        echo "Run this script without --no-build first." >&2
        exit 1
    fi

    case "$(uname -s)" in
        MINGW*|MSYS*|CYGWIN*) classpath="$jar;$dependencies/*" ;;
        *) classpath="$jar:$dependencies/*" ;;
    esac

    echo "Starting the chat server on port $port with Kafka at $broker..."
    java -cp "$classpath" server.Server "$port" "$broker" &
    server_pid=$!

    stop_server() {
        if kill -0 "$server_pid" 2>/dev/null; then
            kill "$server_pid" 2>/dev/null || true
            wait "$server_pid" 2>/dev/null || true
        fi
    }
    trap stop_server EXIT INT TERM

    server_ready=false
    for _ in {1..40}; do
        if ! kill -0 "$server_pid" 2>/dev/null; then
            wait "$server_pid"
            exit $?
        fi
        if (echo >/dev/tcp/127.0.0.1/"$port") >/dev/null 2>&1; then
            server_ready=true
            break
        fi
        sleep 0.25
    done

    if ! kill -0 "$server_pid" 2>/dev/null; then
        wait "$server_pid"
        exit $?
    fi
    if [[ "$server_ready" != true ]]; then
        echo "The chat server did not become ready on port $port." >&2
        exit 1
    fi

    echo "Opening the local chat client..."
    java -jar "$jar" localhost "$port"
else
    if [[ $# -gt 2 ]]; then
        usage >&2
        exit 2
    fi

    server_address="${1:-172.31.11.172}"
    port="${2:-5001}"
    if ! valid_port "$port"; then
        echo "Invalid chat port: $port" >&2
        exit 2
    fi

    echo "Opening Ravens Chat and connecting to $server_address:$port..."
    java -jar "$jar" "$server_address" "$port"
fi

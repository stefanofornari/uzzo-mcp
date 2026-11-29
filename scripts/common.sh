#!/bin/bash

#
# Shared by the scripts of this directory (sourced, not run).
#
# UZZO_MCP_URL  MCP endpoint (default http://localhost:8990/mcp); start the server with
#               --server.port=8990, or point this to the port written in its log
# UZZO_MCP_SESSION_FILE  where the session id is kept between scripts
#

UZZO_MCP_URL="${UZZO_MCP_URL:-http://localhost:8990/mcp}"
UZZO_MCP_SESSION_FILE="${UZZO_MCP_SESSION_FILE:-${TMPDIR:-/tmp}/uzzo-mcp-session}"

# Prints the JSON messages of a response, whether the server answered with plain
# JSON or with a server-sent event stream.
mcp_json() {
    local body
    body=$(cat)
    if printf '%s' "$body" | grep -q '^data:'; then
        body=$(printf '%s\n' "$body" | sed -n 's/^data: *//p')
    fi
    if command -v jq >/dev/null 2>&1; then
        printf '%s\n' "$body" | jq .
    else
        printf '%s\n' "$body"
    fi
}

# Reads the session id saved by initialize.sh, or stops with a hint.
mcp_session() {
    if [ ! -s "$UZZO_MCP_SESSION_FILE" ]; then
        echo "no session: run scripts/initialize.sh first" >&2
        exit 1
    fi
    cat "$UZZO_MCP_SESSION_FILE"
}

# POSTs a JSON-RPC message in a session: mcp_post <session id> <json>
mcp_post() {
    curl -sS "$UZZO_MCP_URL" \
        -H 'Content-Type: application/json' \
        -H 'Accept: application/json, text/event-stream' \
        -H "Mcp-Session-Id: $1" \
        -d "$2"
}

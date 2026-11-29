#!/bin/bash

#
# Opens an MCP session: initialize, then the initialized notification.
# The session id is saved for the other scripts.
#
# Usage: scripts/initialize.sh
#

. "$(dirname "$0")/common.sh"

headers=$(mktemp)
trap 'rm -f "$headers"' EXIT

curl -sS "$UZZO_MCP_URL" \
    -D "$headers" \
    -H 'Content-Type: application/json' \
    -H 'Accept: application/json, text/event-stream' \
    -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"uzzo-mcp-curl","version":"0.0.0"}}}' \
    | mcp_json

session=$(grep -i '^mcp-session-id:' "$headers" | head -n 1 | cut -d: -f2- | tr -d ' \r\n')
if [ -z "$session" ]; then
    echo "no session id in the response: is the server running at $UZZO_MCP_URL ?" >&2
    exit 1
fi
printf '%s' "$session" > "$UZZO_MCP_SESSION_FILE"

mcp_post "$session" '{"jsonrpc":"2.0","method":"notifications/initialized"}' >/dev/null
echo "session $session saved in $UZZO_MCP_SESSION_FILE" >&2

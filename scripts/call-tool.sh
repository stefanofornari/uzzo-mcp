#!/bin/bash

#
# Calls a tool (needs an open session, see initialize.sh).
#
# Usage: scripts/call-tool.sh <tool name> [arguments as JSON, default {}]
#   e.g. scripts/call-tool.sh GetPublicAddress
#

. "$(dirname "$0")/common.sh"

if [ $# -lt 1 ]; then
    echo "usage: $(basename "$0") <tool name> [arguments as JSON]" >&2
    exit 1
fi

name=$1
arguments=${2:-'{}'}

session=$(mcp_session) || exit 1

mcp_post "$session" \
    "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"$name\",\"arguments\":$arguments}}" \
    | mcp_json

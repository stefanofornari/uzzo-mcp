#!/bin/bash

#
# Lists the tools of the server (needs an open session, see initialize.sh).
#
# Usage: scripts/list-tools.sh
#

. "$(dirname "$0")/common.sh"

session=$(mcp_session) || exit 1

mcp_post "$session" '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}' | mcp_json

#!/bin/bash

#
# The whole roundtrip: open a session, list the tools, call GetPublicAddress.
#
# Usage: scripts/roundtrip.sh
#

dir=$(dirname "$0")

"$dir/initialize.sh" && "$dir/list-tools.sh" && "$dir/call-tool.sh" GetPublicAddress

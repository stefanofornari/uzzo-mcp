# Notes — tools/US-000009

## Verification status
Verified by the author on JDK 21: the package was built and the manual roundtrip (`scripts/roundtrip.sh` against `bin/uzzo-mcp`) worked. The story is `DONE`.

## Decisions
- `demo-tools.jar` is built by the Assembly plugin from `target/classes`, `ste/uzzo/mcp/demo/**` only (`src/main/assembly/demo-tools.xml`, format `jar`); the file is `target/uzzo-mcp-server-<version>-demo-tools.jar`.
- The distribution descriptor (`bin.xml`) copies it to `tools/demo-tools.jar`. The `make-demo-tools` execution is declared before `make-assembly` so the jar exists when the package is built.
- The server jar excludes `ste/uzzo/mcp/demo/**` through `maven-jar-plugin`, so it holds no tool class.

## What to check on the first run
1. `mvn clean package` succeeds; the package has `tools/demo-tools.jar`, and `unzip -l` of it lists only `ste/uzzo/mcp/demo/GetPublicAddress.class`.
2. `unzip -l lib/uzzo-mcp-server-*.jar` (the fat jar) shows no `ste/uzzo/mcp/demo`.
3. `scripts/roundtrip.sh` against `bin/uzzo-mcp --server.port=8990` lists and calls `GetPublicAddress`.

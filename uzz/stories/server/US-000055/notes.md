# server/US-000055 — Notes

## Plan
- `src/main/dist/config/tool-grants.json`: entry `uzzo-llm-tools.jar!ste.llm.tools.maven.MavenTools` with `jvm e processes` and `varenv r PATH`, preceded by the warning comment; the header comment adds `processes` to the `jvm` operations.
- `README.md`: new section "The Maven tool" (warning first, what the tool does, the two approvals, the grants-file entry, `process:e:mvn` and its session-only choice, what a denial logs); the grants-file paragraph lists `processes` with the other `jvm` operations.
- `src/main/assembly/bin.xml`: the package now ships `README.md` at its root, because the acceptance criteria have the administrator read it in the distribution package.

## Decisions
- `MavenTools` was already in the `uzzo-llm-tools.jar` of the pinned uzzo-llm version: no version change.
- The listing scenario is tested on `ToolJarLoader` with the shipped tools jar, like the other uzzo-llm tool tests, rather than by starting the packaged server.
- The warning in the grants file sits in the comment immediately before the entry, so that deleting the entry (to disable builds) is the documented way out.

## Tests
- `tools/ShippedMavenToolsTest`: `Maven` listed from `uzzo-llm-tools.jar`; the shipped entry has exactly `jvm {e: [processes]}` and `varenv {r: [PATH]}` and the file loads; README and grants file both carry "outside the sandbox" and `process:e:mvn`, the file's warning before the entry.

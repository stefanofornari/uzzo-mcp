# Project Name: UzzoMCP Server — domain "sandbox", user information grant
**Version:** 0.0.0-SNAPSHOT

## Overall Description
Some libraries inside a tool ask the JDK who owns a file (`Files.getOwner`, the owner of `PosixFileAttributes`). The sandbox denies it today, because `RuntimePermission accessUserInformation` is never granted (`sandbox/US-000021`). The first case found is the `GitInit` tool of uzzo-llm: JGit looks up the owner of a repository directory and the call fails with `Denied ("java.lang.RuntimePermission" "accessUserInformation")`.

This scope opens that permission as a **grant that the person decides**, like directories and the internet, and not as an entry of the administrator's grants file: what the permission gives (the names of the users and groups that own files) is something a person can judge from the dialog, unlike an environment variable or a system property. The main scope (`uzz/stories/scope.md`) keeps the summary and links here.

### The grant
- **Syntax:** `userinfo:r:/`, written like every grant, `resource:mode:target`. The mode is `r` only (it reads, it cannot change anything) and the target is `/` only (any file the tool can otherwise reach; narrower targets are for later). Any other mode or target, and any other spelling, is refused at registration with an error that names the grant, and the person is not asked.
- **What it allows:** `RuntimePermission accessUserInformation`, which the JDK checks when code looks up the user or group of a file. It gives names, nothing else: the file itself still needs its own grant (a directory grant, or the tool's `fs` entry in the grants file), because the JDK checks the read of the file as well.
- **Same rules as the other grants:** requested by the agent at registration, valid only once the person accepts it, decided on its own in the dialog (`server/US-000033`), with a limited lifetime that the person chooses (`ASK`, `SESSION` or `DURATION`; `sandbox/US-000023`), bound to the session of the agent (`sandbox/US-000022`), kept in memory only. With `ASK` the person is asked the first time a call uses it, and the answer lasts for that call (`sandbox/US-000034`).
- **Dialog:** the grant is described as "Look up the user and group that own files" with the warning "The tool can learn the names of the users and groups that own files. It does not give access to the files." When asked at the time of use, the question names the agent and the tool, for example "UzzoCoder: the tool GitInit wants to look up the user and group that own files".
- **Only inside a tool call:** like directory and internet grants, it is judged with the call context. An operation checked on a thread with no call context (a static initializer run at startup, a thread of a library that outlives the call) finds no grant and is denied without asking (`sandbox/US-000034`, note 6).

### Decisions taken
- It is **not** an operation of the `jvm` resource of `config/tool-grants.json`: `accessUserInformation` is not among its operations (the full list of `jvm` operations is in `uzz/stories/scope.md`, "Grants catalogue"), so the administrator's file cannot bypass the person's decision. An entry added for it in the file during the investigation was removed again.
- Other JVM permissions stay never granted (`sandbox/US-000021`, note 3): this scope adds one grant for one permission, not a general way to grant JVM permissions to agents.
- Documentation is part of the work: the main scope, the README, `docs/client-library.md` and `src/main/docs/client-library.md` say how to request the grant and what the dialog shows. The clients (agents) are changed by their own authors to request it; the server only needs to document the grant.

### Technical risk to settle first
JGit may ask for the permission outside a tool call, for example from a static initializer of a library class first reached by another thread. Then the grant could not apply and `GitInit` would still fail after the person accepted. The first story proves it with the real `GitInit` of uzzo-llm against the running server; if it is checked outside a call, the answer (for example a different mechanism for libraries that look up owners at class initialisation) is decided before any further work.

## In-Scope Capabilities
* **Registration**:
  - [ ] `userinfo:r:/` is a valid grant of a registration request (tool and HTTP); every other `userinfo` mode, target or spelling is refused with an error that names the grant, before the person is asked
  - [ ] The error for an unknown resource lists `fs`, `http`, `https`, `userinfo` and `process` (`process` from `uzz/stories/server/scope.md`)
* **Dialog**:
  - [ ] The grant is shown with its plain-words description and warning, and decided on its own with the lifetimes `ASK`, `SESSION` and `DURATION`
  - [ ] With `ASK`, the question at the time of use names the agent, the tool and what it wants
* **Sandbox**:
  - [ ] `RuntimePermission accessUserInformation` is allowed to tool code when the session of the running call holds an active `userinfo` grant, and denied otherwise with a reason that names the permission
  - [ ] No call context, an ended grant or a grant of another session gives nothing
  - [ ] Every other permission stays denied as before, `RuntimePermission` ones included
* **Documentation and client**:
  - [ ] Main scope, README, `docs/client-library.md` and `src/main/docs/client-library.md` describe the grant, its warning and how to request it
  - [ ] The grants-file documentation lists the `jvm` operations of the grants catalogue (`uzz/stories/scope.md`) and says that `accessUserInformation` is not one of them

## Out-of-Scope / Future Enhancements
* An entry for it in `config/tool-grants.json` (the administrator's file stays for what a person cannot judge)
* A general mechanism to grant other JVM permissions to agents
* Narrower targets (for example only some users or directories) and listing or searching the users of the machine
* Changing the owner or the permissions of a file
* A constant or helper for the grant string in the client library, and any change to the clients themselves (they are updated by their authors)
* Unattended acceptance of this grant (as for every grant, scoped later)

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS), Maven, Spring Boot, Spring AI MCP, the Swing dialog of `server/US-000027`
* **Target Systems/Platforms**: standalone JVM 21 with `-Djava.security.manager=allow`; the case found is on Linux, where the JDK checks `accessUserInformation` for owners and groups of files
* **Project Reference Docs**:
  - Coding Standard: `uzz/project/coding_standard.md`
  - Development Framework: `uzz/project/development_framework.md`
  - Related: `uzz/stories/scope.md` (grants, call context), `sandbox/US-000024`, `sandbox/US-000025`, `sandbox/US-000034`, `tools/US-000026`, `server/US-000027`, `server/US-000033`

### Keywords
* sandbox
* grants
* userinfo
* accessUserInformation
* dialog
* registration
* jgit

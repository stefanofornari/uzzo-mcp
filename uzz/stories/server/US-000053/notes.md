# server/US-000053 — Notes

## Plan
- `GrantSyntax`: new `process` resource; mode `e` and target `mvn` only, each other mode or target refused with an error naming the grant; the unknown-resource error now ends with "use fs, http, https, userinfo or process".
- `sandbox/ProcessGrant`: holds `process:e:mvn` (`MAVEN`, `isMaven`), the single place that spells it; `sandbox/US-000054` will use it to judge the permission.
- `GrantDescription`: new kind `PROCESS` with the text and warning of the scope.
- `ApprovalPanel`: a `PROCESS` card gets its own chooser (`Don't Allow` selected, `This session`), with no *Default* checkbox; `followsDefault` keeps a `null` at its index so the indexes of the other grants are unchanged and it never follows the Default section.
- `AgentRegistration`: defence in depth: whatever the approver answers, a `process:e:mvn` decision with a lifetime other than `SESSION` is refused and logged at WARN. The panel cannot produce one, but `AgentApprover` is an interface and other approvers (tests, a future unattended approver) could.

## Decisions
- The default of the Maven card is *Don't Allow*, not *Ask me every time* like the other cards: pressing Grant without looking must not allow a build outside the sandbox.
- `AskDialog` (ask at the time of use) is not changed: a `process` grant is never `ASK`, so it never reaches it.
- No display: unchanged, the approver denies every grant of the request, the Maven one included.

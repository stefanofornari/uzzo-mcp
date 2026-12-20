# Notes — server/US-000033

1. `Decision` stays the answer for one grant; `Decisions` is the answer for a request, one `Decision` per grant in the order of the request. A grant that the answer does not cover is denied, so a short or empty answer can never grant more than the person chose.
2. Each card of the dialog has one combo box: *Don't Allow*, *Ask me every time*, *This session*, *For 5 minutes*, *For 30 minutes*, *For 1 hour*, *For 8 hours*, *For 24 hours*. Each timed item carries its `Duration` in `ApprovalPanel.Choice`; the minutes spinner and the clamping are gone because no item can exceed 24 hours.
3. `Lifetime.CALL` and the binding of a grant to its first call are gone (`Grant.boundCall`, the CALL branches of `GrantStore`). An `ASK` grant is stored for the session and is never returned by `GrantStore.find`/`findMatching`; `sandbox/US-000034` adds the lookup that makes the sandbox ask.
4. The tests of the Swing classes were dropped on purpose (US-000027); `ApprovalDemo` shows the dialog by hand.

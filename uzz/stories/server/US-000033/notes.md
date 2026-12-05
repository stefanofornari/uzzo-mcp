# Notes — server/US-000033

1. `Decision` stays the answer for one grant; `Decisions` is the answer for a request, one `Decision` per grant in the order of the request. A grant that the answer does not cover is denied, so a short or empty answer can never grant more than the person chose.
2. Each card of the dialog has a combo box (*Don't allow*, *Ask me every time*, *This session*, *For a number of minutes*) and a minutes spinner that is enabled only for the last one. The minutes are clamped to 1..1440 when the decision is built.
3. `Lifetime.CALL` and the binding of a grant to its first call are gone (`Grant.boundCall`, the CALL branches of `GrantStore`). An `ASK` grant is stored for the session and is never returned by `GrantStore.find`/`findMatching`; `sandbox/US-000034` adds the lookup that makes the sandbox ask.
4. The tests of the Swing classes were dropped on purpose (US-000027); `ApprovalDemo` shows the dialog by hand.

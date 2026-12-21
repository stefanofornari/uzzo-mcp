# Notes — server/US-000047

1. `ApprovalPanel` keeps the combo box of a grant that follows the default in step with the Default section (`showDefault`), so what the card shows is what is answered; `chosen()` still reads the Default section for those grants and the card's own combo only for unchecked ones.
2. `several` (two or more grants) decides whether the Default section and the checkboxes exist at all. The single card, with or without the heading and section words of the expired-grant question, is exactly as before: the same `choice-0` combo box, enabled, *Ask me every time* selected.
3. Component names the tests rely on: `default-choice` (the Default section), `choice-N` (own choice of grant N), `default-N` (its checkbox), `grant` and `deny`.
4. `ApprovalPanelTest` presses the buttons of the panel without a window; before this story the Swing classes had no tests (`server/US-000033`). `ApprovalDialog`, the window itself, is still checked by hand with `ApprovalDemo`.

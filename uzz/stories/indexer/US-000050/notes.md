# US-000050 notes

- `ProjectIndexes.open` (the registration) retries an index that failed; `current` (the tools) never does, so a broken index is not reopened by every tool call. A re-registration in the same session also retries, which is what lets a fixed cause take effect without a restart.
- The reason for the client is worked out where the failure is caught (`reasonOf`) and kept on the project (`unavailable()`); `SessionTools` passes it unchanged as the message of the tool error. Locked, corrupt (also index format too old or too new) and any other open failure are told apart.
- A failure after the index is open (the first pass, the watcher start) is logged at ERROR but is not `unavailable()`: the index stays open and keeps answering.
- When the writer or indexer cannot be built, what was already opened is closed, so a failed attempt does not leave a lock behind for the retry.
- The tests make the failures real (a second `IndexWriter` for the lock, an overwritten `segments_N`, a read-only or unreadable directory) and so rely on the tests not running as root.

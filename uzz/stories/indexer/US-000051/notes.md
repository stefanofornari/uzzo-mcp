# US-000051 notes

- The first scan is abandoned at shutdown (`shutdownNow()` is kept, by decision): nothing waits for it. It ends with an `AlreadyClosedException` or an interrupted write, logged at INFO as abandoned. An interrupted write can make Lucene close the writer itself, so the writer is committed only if still open.
- A watcher pass that waits for the first scan (a change made during it) makes `RepositoryWatcher.close()` wait for both.
- `open`, `watch` and `close` of a project exclude each other, so a shutdown leaves no writer or watcher behind; nothing can be opened afterwards.
- "No write.lock remains" is read as "the lock is not held": Lucene's native lock leaves the file in place.

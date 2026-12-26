# US-000049 notes

- `ProjectIndexes.open` returns at once; the index is opened, then the embedding model is loaded, then the watcher is started, then the first pass runs. `opened()` completes before the model load and the pass, so tools can search what is already indexed.
- The watcher starts **before** the first pass, so a change made during the pass is not missed (passes are serialized by the indexer).
- Registration opens the project whatever the answer to the grants request (the `onRegistered` hook fires in every case); a base directory that does not exist is ignored, never created.
- Failures of a file or of the watcher are logged as warnings with the always-provided error callbacks; the per-file listener (and its logging) is left to US-000052.
- The registry's `close()` is only called by Spring at shutdown; closing indexes when sessions end (or are idle) is US-000051.

# US-000052 notes

- The reason of a failed file comes from the type of the exception, never from its message: a parse error of JavaParser quotes the source. Only its position `(line N,col M)` is kept.
- The indexer and the watcher do not guard every call of the error callbacks, so `IndexerLog` never throws.
- `onFileError` only records the exception; the one WARN line of the file is written by `fileProcessed`.

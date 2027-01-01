# Knowledge Base Search & Indexing Reference

Guidelines for locating, exploring, reading, and maintaining articles in `uzz/`. These instructions apply whether or not the optional semantic search/index service is available in the current environment.

## Core Principles

1. **Direct Access Over Search**: The KB layout is known and predictable. When you already know the exact path or identifier (e.g., `uzz/version.md`, `uzz/stories/index.md`, `uzz/stories/<domain>/scope.md`, or a story ID like `US-000101`), open the file directly instead of searching for it.
2. **Occam's Principle (Minimal Assumptions & Calls)**: When competing paths lead to the same answer, take the one with the fewest assumptions and tool calls. If you already have the needed information—or know how to read it directly—do **not** issue additional searches "just in case."
3. **Semantic Search Over Pattern Search**: For conceptual, thematic, or generic queries (e.g., "how do we handle retries?", "auth guidelines"), prefer `Search` over regex/grep/glob pattern matching. Pattern search is only for exact literal strings (e.g., an error code or tag) when `Search` is unavailable or insufficient.
4. **High-Level Structure Before Full Reads**: Prefer `RepoMap` and `Search` over reading all files to understand how the KB is organized, what topics exist, and how articles relate to one another. Drill into specific sections with `FetchSnippet` before reading entire files.

## Decision Matrix

| Situation | With Search Service | Without Search Service (Fallback) |
| :--- | :--- | :--- |
| Known file or story ID (e.g., `US-000101`, `uzz/version.md`) | **Read file directly** (do not call `Search`) | **Read file directly** |
| High-level map of `uzz/` or a subfolder | `RepoMap(directory="uzz/stories")` | Read `index.md` / `scope.md`, or list directory entries |
| Conceptual / generic lookup ("where is X documented?") | `Search(query=..., maxResults=...)` | Grep keywords / `### Keywords` tags, then inspect `index.md` |
| Reading a specific matching section from `Search` | `FetchSnippet(id=<hit.id>)` (if `[truncated]`, read the full file directly) | Read only the relevant section of the matched file |
| Exact literal token / tag / identifier across files | `Search` or pattern search (grep), whichever is narrower | Pattern search (grep) |
| Checking code symbols referenced by a doc/story | `Outline(path=...)` and `Neighbors(id=..., direction=...)` | Read the referenced source file directly |
| After creating, editing, moving, or deleting a KB file | `IndexFile(path=...)`, then `AddSummary(...)` if new/changed | No extra step required |

## Search/Index Primitives

- **`RepoMap`**: Use with a scoped directory (e.g., `uzz/library`, `uzz/stories/auth`) before scanning files one by one. Files marked `summarized: false` are candidates for `AddSummary` once read.
- **`Search`**: Returns ranked metadata hits (`id`, `path`, `fqn`, `headingPath`, `score`) without content. Use the returned `path` and `headingPath` to decide if a hit is actually relevant before calling `FetchSnippet`.
- **`FetchSnippet`**: Fetches the exact text of a Markdown/AsciiDoc section or code document. Because output is size-capped, check for a trailing `[truncated]` marker; only fall back to reading the full file if the truncated tail is needed.
- **`Outline` / `Neighbors`**: Primarily for code references linked from `project/` or `stories/` specs. Use `Outline` instead of reading full source files when verifying signatures, and `Neighbors` (`callees` / `callers`) to trace impact without grepping the codebase.
- **`AddSummary`** *(READWRITE)*: After creating or materially editing a KB file or major spec section, record a concise `summary`, `keywords` (aligned with the article's `### Keywords` section), and `responsibilities`. Do **not** call `AddSummary` on methods or constructors.
- **`IndexFile`** *(READWRITE)*: Call immediately after any add, edit, rename, or delete on a KB file so `Search` and `RepoMap` stay current. Check the returned status (`INDEXED`, `UNCHANGED`, `REMOVED`, `IGNORED`, or `FAILED: reason`); if `FAILED`, report the reason without silently ignoring it.

## Graceful Degradation

Do not fail a task if any of the search/index tools (`Search`, `FetchSnippet`, `Outline`, `Neighbors`, `RepoMap`, `AddSummary`, `IndexFile`) are missing or return an error. Fall back directly to the standard file operations in the Decision Matrix above and continue the `uzzo-kb` workflow normally.
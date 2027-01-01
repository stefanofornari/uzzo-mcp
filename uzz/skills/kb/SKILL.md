---
name: uzzo-kb
description: Manage and structure knowledge base articles across library, project, and user story folders. Use when creating, updating, or organizing markdown documentation, requirements, and user stories.
metadata:
  version: "20261228"
---

# Knowledge Base Management

Standard instructions and guidelines for structuring, organizing, and writing markdown articles within the knowledge base directory structure.

## Knowledge Base Structure

The knowledge base consists of articles written in Markdown, organized into four primary top-level content directories:

- **`library/`**: General reference information, development practices, programming language guides, frameworks, and standard definitions.
- **`project/`**: Project-specific information such as name, version, summary, team roles/people, timeline, online repositories, and architectural overviews.
- **`skills/`**: Uzzo workflow skills
- **`stories/`**: User stories (implemented, in progress, or planned) plus shared scope, users, and index articles. Each story file under `stories/[DOMAIN]/[US-ID]/` represents exactly **one** user story; `stories/` also holds `scope.md`, `users.md`, `index.md`, and optional domain-level `scope.md` files.

### File & Path Rules

- **Four content directories**: Store articles under `library/`, `project/`, `skills/`, or `stories/`; do not place articles directly under the root.
- **Version metadata exception**: The root-level `version.md` is reserved for the knowledge base distribution version. It is generated from the `uzzo-workflow-kb` Maven artifact version and is metadata, not an article. Do not create other root-level files.
- **Subdirectories**: Categorize articles into nested subdirectories under the main folders as appropriate.
- **Full Relative Path References**: Identify and reference articles by their complete relative path (e.g., `stories/auth/US-000101/US-000101.md`).
- **Keywords Requirement**: Every knowledge base article MUST conclude with a `### Keywords` section containing relevant search and categorization tags. This does not apply to `version.md`, which is metadata. It also does not apply to files under `skills/`, which are skill instructions and references; `SKILL.md` files carry YAML frontmatter instead.

## Initialization Precondition

Before creating, moving, or updating knowledge base articles, verify that the target knowledge base root `uzz/` exists and has its required layout (`library/`, `project/`, `skills/`, `stories/`).

- **If missing or incomplete:** Follow the **`uzzo-init`** skill first to create or repair the directory skeleton and baseline files (respecting `uzzo-init`'s idempotent and non-destructive rules), then carry out the requested `uzzo-kb` task.
- **If already present:** Skip initialization and apply the `uzzo-kb` rules below directly.

---

## Discovering, Reading & Indexing the Knowledge Base

The KB structure is deterministic. Prefer direct path access over searching whenever a path or identifier is already known. When exploring concepts, high-level structure, or cross-article relationships, use the semantic search/index service if available, and fall back gracefully to standard file tools if not.

For guidance on minimizing lookups, choosing between direct reads, semantic search, and pattern search, keeping the index in sync, and falling back when search tools are unavailable, refer to:

→ **[Knowledge Base Search & Indexing Reference](references/search.md)**

### Post-Edit Sync (When Search Tools Are Available)

After adding, editing, moving, or deleting any article under `uzz/`:
1. Run `IndexFile` on each changed path (including deleted paths so they are removed from the index).
2. Run `AddSummary` on new or substantially revised files/sections (skipping if the tool is unavailable or the change is trivial).

---

## Knowledge Base Version

When asked for the knowledge base version, read `uzz/version.md` directly and report its version. This is the version of the shipped knowledge base content, not the version of the user's project.

---

## User Story Specification (`stories/`)

Each story file at `stories/[DOMAIN]/[US-ID]/[US-ID].md` must contain exactly **one** user story.

For the complete template, field specifications, INVEST principles, identifier format, acceptance criteria rules, and all authoring standards, refer to the shared reference:

→ **[User Story Standard Reference](references/user_story.md)**

### User Stories Scope

The overall scope of the project or of a domain is summarized in a `scope.md` document under `stories/` or the domain's folder.
Unlike `index.md`, which is a structured table of stories, `scope.md` is a descriptive narrative that summarizes the user stories contained in the folder. Its goal is to serve as a first read that gives enough context to understand the domain without having to open each individual story file.
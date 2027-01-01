---
name: uzzo-code
description: Safely and systematically evaluates, plans, and implements a vertical user story using TDD while updating an active notes.md file and the story's status. Use whenever the user asks to implement, build, or code up a user story (especially one produced by uzzo-story), or asks to work a story from spec to tested code.
metadata:
  version: "20261228"
---

# Skill: Implement User Story

## Goal
Safely and systematically implement a user story from specification to tested code, adhering to project coding standards and architectural rules.

This skill needs to: read and edit files, create files, list directories, and run shell/build commands (to execute the test suite). Use whichever such tools are available in the current environment.
Use skill `uzzo-kb` to learn how to structure project information and Uzzo KB articles. For minimizing lookups, choosing between direct reads and `Search`/`RepoMap`/`FetchSnippet`/`Outline`/`Neighbors`, keeping indexes accurate, and falling back when search tools are unavailable, follow `uzzo-kb`'s `references/search.md`.

## Prerequisites
- **Uzzo Knowledge Base**: The Uzzo knowledge base must be already in place according to Uzzo KB. If any of the top-level folders of the Uzzo KB do not exist, use skill `uzzo-init` to create or repair the project structure.
- **User Story**: The mentioned user story must exist; if it does not, stop and tell the user — this condition should not happen.
- **Tool Chain and Build System**: If the Uzzo KB does not contain information about the type of project (e.g., web booking application), tech stack (e.g., golang toolchain), or build system (e.g., maven), use skill `uzzo-init` to seed or repair `project/development_framework.md` from known facts or by asking the user; use `uzzo-scope` only if the scope's technical context itself needs to be established.

## Input Requirements
- A target user story identified by its qualified ID (e.g., `auth/US-000012`), located at its story file `uzz/stories/[DOMAIN]/[US-ID]/[US-ID].md` (where `[US-ID]` is the bare `US-NNNNNN` folder/file name), with its title, description, and BDD acceptance criteria.
- Project context: `scope.md`, plus the coding-standard and development-framework docs it points to under "Project Reference Docs" (fall back to the project's own convention if `scope.md` doesn't specify one).

---

## Execution Pipeline

### Step 0: Check Prerequisites
Before starting any work, check if the prerequisites are met and if not act accordingly as described in the Prerequisites section.

### Step 1: Story Size & Complexity Assessment
Before writing any code, evaluate the user story against the **INVEST** principles:
- **Sizing Check:** Is this story too large for a single implementation cycle (estimated > 2-3 days of work)?
- **Domain Check:** Does it modify multiple unrelated system domains simultaneously?
- **Action:** If **YES**, halt implementation. Propose a breakdown into 2+ smaller, independent vertical user stories and ask the user for confirmation before proceeding. If **NO**, proceed to Step 2.

### Step 2: Mark In Progress, Then Gather Context & Rules
- Read `uzz/stories/[DOMAIN]/[US-ID]/[US-ID].md`, `uzz/stories/index.md`, `scope.md`, and the coding-standard / development-framework docs directly (do not search for known paths).
- Update the story file's `#### Status` field and its row in `uzz/stories/index.md` to `WIP`, so both the story and the backlog reflect that work has started before diving in; if search tools are available, run `IndexFile` on the story file and `uzz/stories/index.md`.
- Inspect the target codebase and existing domain specifications using the lightest tool that answers the question:
  - Use `RepoMap` on relevant directories (or directory listings if unavailable) to map modules without scanning everything.
  - Use `Search` + `FetchSnippet` (or keyword grep if unavailable) for domain concepts, conventions, or related stories.
  - Use `Outline` for file symbols/signatures and `Neighbors` (`callees`/`callers`) to trace call impact before reading full source files.
- Identify all affected files, modules, and dependencies.

### Step 3: Implementation Strategy (Technical Plan)
Draft a concise execution plan covering:
1. **Target Files:** List files to be created, modified, or refactored.
2. **Data / State Changes:** Any schema updates, state updates, or API contract updates.
3. **Edge Case Handling:** Plan for potential failure points defined in acceptance criteria.

Record the technical plan, design decisions, and trade-offs in `uzz/stories/[DOMAIN]/[US-ID]/notes.md` (create it if missing, following the Additional Instructions on avoiding redundancy).

### Step 4: Test-Driven Implementation (red, green, triangulate, refactor)
1. **Red:** Pick the simplest acceptance scenario. Write one failing test for it — nothing else yet.
2. **Green, the obvious way:** Write the most obvious code that makes it pass, even if that's a constant or hard-coded return. Do not generalize ahead of a test that demands it — an untested generalization is exactly the code TDD exists to avoid writing.
3. **Triangulate:** Write a second test whose expected result the current (possibly constant) implementation cannot satisfy — a different input, a case that shouldn't trigger the behavior, or, for anything involving more than one item, a multi-item case where only one should be affected. If it fails, generalize the implementation just enough to pass both tests — no further. If it happens to already pass, the implementation was already general enough; move to the next scenario instead of adding redundant tests. Repeat one differentiating test at a time until every acceptance scenario is covered.
4. **Run the tests:** Run specific tests during the development of one piece of functionality; run all tests in the affected test class once that scenario is done, to catch regressions (Step 5 runs the full suite).
5. **Refactor:** Clean up the implementation to strictly match the rules in the coding-standard doc without breaking passing tests. Use `Outline` / `Neighbors` when checking callers or signatures before renaming or splitting symbols.
6. **Update notes:** Append notable decisions, deviations, or trade-offs discovered during implementation to `notes.md`.

### Step 5: Acceptance & Scope Verification
- Run the full test suite to ensure no regressions occurred.
- Perform a line-by-line self-check against the user story's acceptance criteria.
- Confirm no "Out-of-Scope" features accidentally leaked into the implementation.
- Ensure `notes.md` reflects the final decisions before changing the status.
- If everything above passes, update the story file's `#### Status` field and its row in `uzz/stories/index.md` to `DONE`. If anything fails, leave both at `WIP` and report exactly what's still failing.
- **Post-edit sync (when search tools are available):** Follow `uzzo-kb`'s post-edit sync (`IndexFile` on `uzz/stories/index.md`, `notes.md`, and modified code/doc paths; `AddSummary` on new or materially revised files/sections, excluding methods and constructors).
- Output a summary of modified files and test results for developer review.

## Additional Instructions
- **Never** try to inspect jars or decompile/javap classes without flagging it first — that's a strong smell of information that should be available elsewhere. Instead, **stop** and **ask** where such information can be found.
- Track comments, technical decisions, design choices, and trade-offs in a `notes.md` file at `uzz/stories/[DOMAIN]/[US-ID]/notes.md`, alongside the user story file.
- Do not add redundant information to `notes.md` — nothing that's already covered in the coding-standard doc, the development-framework doc, or any other generic project description.
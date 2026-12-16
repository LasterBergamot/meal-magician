# Before and while creating a PR

Read by the `create-pr` and `triage-dependabot` skills (from `ai-common`). The skills hold
the procedure; this file holds the project's rules and values.

## Repo and branches

- **Repo:** `LasterBergamot/meal-magician`. **Base branch:** `main` (the only long-lived branch).
- **Branch names:** `feat/<issue>-…`, `fix/<issue>-…`, `chore/<issue>-…`, `docs/…`.
- **Protected:** `main` changes only through PRs that pass `Lint & test`, `Migrations (Postgres)`,
  `E2E` and `Docs updated`.
- **Who merges:** for issues in `PLAN.md` the agent merges its own PR once all required checks
  are green (D22); anything else waits for the owner.
- **Merge method:** a merge commit (`gh pr merge <n> --repo LasterBergamot/meal-magician --merge`),
  never squash or rebase. GitHub deletes the remote branch on merge.
- **Commit subjects:** `#N - <imperative summary>`.

## Dependabot

- Before creating a PR, check open alerts (`gh api repos/LasterBergamot/meal-magician/dependabot/alerts`,
  filter `"state": "open"`) and open Dependabot PRs (`gh pr list --state open --author "app/dependabot"`).
- A Dependabot PR is **blocking** if its checks fail, it conflicts, or it is a major bump (or
  touches a core dependency) whose effect can't be shown to be safe; otherwise non-blocking.
  Merge non-blocking ones only after the user confirms, then merge `main` into the branch and
  re-run `task lint` and `task test`.
- **Core dependencies:** Spring Boot (and its BOM), Spring Modulith, Spring Security, Spring AI,
  Flyway, JTE, Hibernate, the Postgres driver, Testcontainers.
- **Lock/catalog:** versions live in `gradle/libs.versions.toml`; never edit generated lock
  files by hand (if dependency locking is enabled: `./gradlew dependencies --write-locks`).

- **APM PRs** (the `ai-common` skills): Dependabot updates only `apm.yml` and `apm.lock.yaml`. Run
  `apm install --force` on its branch, review `git diff .claude/` and commit the result; `Lint &
  test` fails until then. Add any new context value the skills need in the same PR.

## Gates, in order

1. `task lint` (Spotless + Checkstyle Javadoc presence).
2. `task test`: 100 % JaCoCo line + branch coverage; the Modulith verify, endpoint-auth,
   tenant-isolation and template-literal tests pass. Every new or changed class has tests
   (`.claude/rules/tests.md`).
3. `task test-e2e` if the diff touches `src/main/jte/**`, `src/main/resources/static/**`,
   security config, `Dockerfile` or `compose*.yml`. It needs Docker; tell the user first.
4. `task migrate-check` if the diff touches `src/main/resources/db/**`.
5. The `convention-reviewer` agent on the diff, before the PR is opened. Fix the real findings; say
   in the PR which ones you rejected and why.

## Docs

- Always run the `update-documentation` skill (doc map: `.claude/context/docs.md`).
- The PR needs a docs diff, or a `No doc impact: <reason>` line in the body plus the `no-docs`
  label (adding a label is state-changing: ask first).
- Use `.github/pull_request_template.md` for the body.

## Issues

- `Closes #N` only when the issue's **Acceptance** checklist is fully met; `Refs #N` otherwise.
  Write it as plain text: inside backticks GitHub ignores it, and the issue stays open (#200).
- After the merge, check that the issue really closed (`gh issue view N --json state`).
- Tick the matching `PLAN.md` checklist item and add a progress-log row in the same PR.

## After a merge

Read by the `close-out` skill.

- **Plan:** `PLAN.md`: tick the item and name the PR; a changed decision is an amendment in its
  D-table (`*(Amended YYYY-MM-DD; was …)*`).
- **Log row:** `PLAN.md` §10, `| YYYY-MM-DD | **What landed** (#issue, PR #n). One or two sentences. | decisions, issues |`.
- **Then:** a merge that changes the app releases and deploys it by itself (`workflow.md`,
  "Releases"). Check that the release run ended green and that its smoke test passed.
- Agents don't close epics.

# Claude Code setup: context layout and skills

## How the project context is organised

| Where | Loaded | Holds |
|-------|--------|-------|
| `CLAUDE.md` | at session start | what the project is, the always-on rules, the router table |
| `.claude/rules/*.md` | when Claude reads or edits a file matching the `paths:` globs | the detail for one area |
| `.claude/context/*.md` | only when you (or a skill) read it | workflow, PR checklist, issue conventions, doc map, audit setup, this file |
| `apm.yml`, `apm.lock.yaml` | by the `apm` CLI | which `ai-common` version the generic skills come from |

- A rule file **without** `paths:` loads at every session start; always give it `paths:`.
- Explore and Plan subagents load neither `CLAUDE.md` nor the rules: name the rule file in their prompt.
- Globs are relative to the repo root. Until the code exists some globs match nothing;
  `DocsToolingTests` (`task docs:check`) fails on dead globs, missing router paths, a rule file
  without `paths:` or not named in `CLAUDE.md`, and `CLAUDE.md` > 100 lines. A glob that matches
  nothing yet goes into its `NOT_YET` list with a reason; the test fails once it starts matching,
  so remove it then.

Which file to update when you change something:

| You changed | Update |
|-------------|--------|
| module structure, events, package rules | `.claude/rules/java-modules.md` |
| entities, Flyway, H2/Postgres notes | `.claude/rules/persistence.md` |
| auth, allowlist, invites, headers, prod config | `.claude/rules/security.md` |
| templates, htmx/Alpine/Tailwind, i18n, PWA | `.claude/rules/web-ui.md` |
| test conventions, fixtures, coverage config | `.claude/rules/tests.md` |
| Dockerfile, Compose, Cloud Run, workflows | `.claude/rules/container.md` |
| docs rules, wiki pages | `.claude/rules/documentation.md` |
| tasks, env vars, branches, release, which model/effort the planner, coordinator and subagents use | `.claude/context/workflow.md` |
| PR rules, Dependabot rule, gates | `.claude/context/pr-checklist.md` |
| labels, milestones, epics, board | `.claude/context/issues.md` |
| docs pages added/removed | `.claude/context/docs.md` |
| audit scope | `.claude/context/audit.md` |
| pages, widths or themes a UI review covers | `.claude/context/ui-review.md` |
| a generic skill or agent | the `ai-common` repo, not here |
| skills, settings, this layout | this file |

## Skills (`.claude/skills/`)

All current skills come from the owner's `ai-common` repo via
[APM](https://github.com/microsoft/apm), pinned in `apm.yml` (a `workflow-v…` tag):
`new-issue` (haiku), `create-pr` (sonnet), `triage-dependabot` (sonnet),
`update-documentation` (sonnet), `repo-audit` (opus), `close-out` (sonnet) and `setup-project`
(haiku). Agents: `convention-reviewer` (sonnet, reviews a diff before the PR), `ui-reviewer`
(sonnet, reviews screenshots) and `issue-planner` (opus, writes execution briefs). They hold the
procedure; this repo's values live in `.claude/context/`.

- **They call each other.** `repo-audit` is the umbrella audit: it also calls the specialist skills
  that are installed (technical debt, tests, accessibility, security) and reports what it couldn't
  cover. `create-pr` runs the reviewers, and offers `close-out` after the merge.

- The deployed copies are **committed**; `apm_modules/` is git-ignored.
- **Never edit a deployed skill here.** Change it in `ai-common`, tag a release, then here:
  finish Dependabot's PR, or bump the tag in `apm.yml` yourself: `apm install --force`, review
  `git diff .claude/`, run `apm audit --ci --no-policy`, commit `apm.yml`, `apm.lock.yaml` and the deployed files together.
- **Dependabot proposes new versions** weekly (#254), but changes only `apm.yml` and
  `apm.lock.yaml`. CI (`Lint & test`) fails until the installed files are committed too, and also
  when an installed skill was edited by hand.
- Project-specific skills (none yet) live only here.
- `.claude/settings.json` (shared) allows `task` and `go-task` `lint/test/test:fast/format/build/doctor`, asks before git
  state changes, `gh pr create/merge` and `gcloud`, and denies reading `.env*`.
  `.claude/settings.local.json` is personal and git-ignored.

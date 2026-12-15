---
paths:
  - "Dockerfile"
  - ".dockerignore"
  - "compose*.yml"
  - ".github/**"
  - "Taskfile.yml"
---

# Container, Compose, CI, Cloud Run

- **Dockerfile:** multi-stage (Gradle/JDK 25 build → JRE 25 runtime), base images **pinned by
  digest**, non-root user uid 10001, `HEALTHCHECK` on `/actuator/health`, AppCDS archive built
  at image build time (PLAN.md D17). Only the unpacked boot jar (`app.jar` + `lib/`, from
  `-Djarmode=tools extract`: CDS cannot read a fat jar's nested jars) and the cache go into the
  final image. The cache is a JDK 25 AOT cache (`-XX:AOTCacheOutput`, built on AppCDS) recorded by
  a training run with the `dev` profile (in-memory H2) and `-Dspring.context.exit=onRefresh`. It is
  only valid for the same JRE, classpath and heap flags, so `ENV JAVA_TOOL_OPTIONS` is set before
  the training `RUN`. A stale cache is ignored at run time, never fatal; check the start time
  after touching the Dockerfile or the JVM flags. The runtime image has no curl or wget, so the
  `HEALTHCHECK` uses bash's `/dev/tcp`.
- `JAVA_TOOL_OPTIONS` sets memory via `-XX:MaxRAMPercentage`, never a fixed `-Xmx` larger than
  the Cloud Run memory limit. It also holds `-XX:TieredStopAtLevel=1` (#210): the fast compiler only,
  because a cold start is mostly CPU time. The Dockerfile and `release.yml` each set the variable and
  must agree, or the JVM may ignore the AOT cache without an error; `JvmFlagsTest` compares them.
- **Cold start and Neon (#211):** `DatabaseWakeUp`, called first in `main`, opens and closes one
  connection on a second thread when `SPRING_DATASOURCE_URL` is a Postgres address, so Neon wakes while
  Spring loads. It runs once per start, never on a timer (D11), and logs nothing.
- **compose.yml:** Postgres with pgvector for local dev. **compose.e2e.yml:** app image + Postgres
  + a stub OIDC provider (`navikt/mock-oauth2-server`, digest-pinned, config in
  `src/e2eTest/stub-oidc/config.json`), used only by `task test-e2e` / `task test-e2e:run`. The app discovers the stub as
  `http://oidc:18081` and Chromium maps `oidc` to `127.0.0.1` (`--host-resolver-rules`) with the
  port published under the same number, so token issuer and browser URL agree. The e2e app runs
  with the `postgres` profile, not `prod` (plain HTTP on localhost).
- **CI** (`.github/workflows/`): every job calls `task` targets; `permissions:` minimal per
  workflow; third-party actions pinned to a commit SHA; `concurrency` set; Gradle cache via
  `gradle/actions/setup-gradle`. Required checks report on every PR (no path filters on them).
  Labels and PR titles reach scripts only through `env:` (no `${{ }}` inside `run:`).
- **Release (D13, #51):** `release.yml` runs by itself after the `CI` workflow succeeds on a push to
  `main` (`workflow_run`), and by hand (`workflow_dispatch`: optional `version`, or `bump`). A `plan`
  job runs `scripts/next_release.sh` (next patch version; label `release:minor` / `release:major`
  on the merged PR; no release for docs/CI-only changes or a commit older than the last release),
  then the `release` job: check version + green CI → bump version on a detached commit → build + push to Artifact
  Registry → `gcloud run deploy` (auth by Workload Identity Federation, no keys; config from
  GitHub variables, secrets via `--set-secrets`, env vars joined with `^|^` because
  `MM_ADMIN_EMAILS` holds emails, so `@` would clash, and may contain commas) → poll `/actuator/health` → `task smoke -- <url>` (#58: `scripts/smoke.sh`, curl only, public pages, no credentials; once per release, never in `ci.yml` or on a timer) → push the `vX.Y.Z` tag last.
  Then it creates a GitHub Release with generated notes. Runs queue, never cancel. It is the one
  workflow with `contents: write` and `id-token: write`, and as a `workflow_run` workflow it must
  only check out the commit CI passed on `main`, never pull-request code.
- **Monthly image check (#215):** `image-check.yml` (cron, 1st of the month; or by hand, optionally for
  another version) pulls the image Cloud Run serves and scans it with the CI gate's rules.
  `scripts/image_check.sh` opens, comments on or closes one issue (`ImageCheckScriptTest`). Issue and log
  are public: numbers only, never a package or a CVE; details go to code scanning, category
  `live-image`. (The sign-in steps do print the project id, here and in `release.yml`: it is a
  repository variable, and GitHub hides only secrets.) It signs in as `mm-deployer`, so it runs from `main` only and must never deploy.
  It sends the app no request (D11). The trial build of `main` may fail without losing the report. No keep-alive trick against GitHub's 60-day switch-off: GitHub
  blocked the best-known project for that over its terms.
- **Cloud Run + Neon (D11):** min 0 / max 1 instances, request-based billing; nothing in the app
  or CI may ping the app or the database periodically. Secrets in Secret Manager, config in
  GitHub variables, never in the repo. Runbook: `documentation/Hosting-Setup.md`.
- Trivy scans the image in CI and uploads SARIF. The gate fails on any fixable HIGH/CRITICAL finding,
  and a pinned base image lags behind Ubuntu, so the runtime stage runs `apt-get upgrade`. Keep
  `APT::Update::Error-Mode=any` there: without it a failed download passes silently. `ci.yml`
  passes the date as `OS_UPDATES_DAY`, so the layer cache never serves updates older than a day.
  The step stays **before** the AOT training run, which records the final image's JRE setup.

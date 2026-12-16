# Hosting Setup

Runbook for hosting on **Google Cloud Run + Neon Postgres** (PLAN.md D11, D13, D17, D23) and the
owner's **one setup session**: every console step is done once, up front, so agents can build,
deploy and verify the rest from CI. **Status:** the setup session was done by hand on 2026-11-01
(parts 1–8); the app is deployed from #17/#18 on. A script that can check or recreate it is #27.

**What goes where:**

| Thing | Where | Why |
|---|---|---|
| The app | Cloud Run service `meal-magician`, region `europe-west3` (Frankfurt) | scales to zero, pay per request, free tier |
| Container images | Artifact Registry repo `meal-magician` (`europe-west3`) | Cloud Run pulls from it |
| Database | Neon project `meal-magician`, `aws-eu-central-1` (Frankfurt), Postgres 17 | serverless Postgres with pgvector, suspends when idle, free tier |
| Secrets (`google-client-secret`, `db-password`) | Secret Manager | never in the repo or in GitHub |
| Non-secret config (project id, client id, DB URL, admin e-mails) | GitHub Actions *variables* | the deploy workflow passes them to Cloud Run |
| CI's permission to deploy | Workload Identity Federation → service account `mm-deployer` | no long-lived keys anywhere |
| The app's own identity | service account `mm-runtime` | may only read the two secrets |

> Consoles change from time to time; the labels below are the ones as of late 2026. If one
> differs, look for the closest match. Check the current free-tier limits of Cloud Run and Neon
> and note what you find here.

**Before you start:** a credit card for Google Cloud billing (needed even when usage stays free; a
$5 budget alert warns you long before anything real is spent), and about an hour.

## Part 1: Google Cloud project and billing (about 10 minutes)

1. Open <https://console.cloud.google.com/>. If you have no `meal-magician` project yet: **project
   picker → New project**, name `meal-magician`, **Create**, then select it.
2. **☰ → Billing**. If the project has no billing account: **Link a billing account** → create one
   (country, card). New accounts may get free trial credit; that is fine.
3. **Billing → Budgets & alerts → Create budget**: name `meal-magician`, scope this project,
   amount **$5**, keep the alert thresholds (50/90/100 %), e-mail to billing admins. **Finish**.
4. **☰ → Cloud overview → Dashboard**: note the **Project ID** (like `meal-magician-123456`)
   and the **Project number** (digits only). You need both below.

## Part 2: Google sign-in client (about 10 minutes)

Follow [[Auth Setup]] parts "the project and consent screen" and "the client", in this same
project. The two redirect URIs are:

- `http://localhost:8080/login/oauth2/code/google`
- `https://meal-magician-<PROJECT_NUMBER>.europe-west3.run.app/login/oauth2/code/google`

Cloud Run's service URL is predictable (`<service>-<project number>.<region>.run.app`), so the
second URI can be added before the first deploy. Keep the client id and secret at hand.

The service also gets a second, hashed address (`https://meal-magician-<hash>.a.run.app`, the one
`gcloud run services list` prints). Only the project-number address above is registered, so always
sign in on that one: on the hashed address Google answers `redirect_uri_mismatch` ([[Auth Setup]],
the note under "One client, two redirect URIs").

## Part 3: Cloud Run plumbing, in Cloud Shell (about 10 minutes)

Use **Cloud Shell** (the `>_` icon top right in the console): `gcloud` is installed and signed in
there, nothing to set up on your machine. Paste the blocks one at a time and wait for each to
finish. If Cloud Shell asks to **Authorize**, allow it.

1. Settings used by every later command (replace the two values in `<>`):

   ```bash
   PROJECT_ID=<your project id>
   PROJECT_NUMBER=<your project number>
   REGION=europe-west3
   REPO=LasterBergamot/meal-magician
   gcloud config set project "$PROJECT_ID"
   ```

2. Turn on the APIs (takes a minute):

   ```bash
   gcloud services enable run.googleapis.com artifactregistry.googleapis.com \
     secretmanager.googleapis.com iamcredentials.googleapis.com sts.googleapis.com
   ```

3. The image repository:

   ```bash
   gcloud artifacts repositories create meal-magician \
     --repository-format=docker --location="$REGION" \
     --description="Meal Magician images"
   ```

4. The two service accounts and their rights:

   ```bash
   gcloud iam service-accounts create mm-runtime --display-name="Meal Magician app"
   gcloud iam service-accounts create mm-deployer --display-name="Meal Magician GitHub deploys"
   RUNTIME=mm-runtime@$PROJECT_ID.iam.gserviceaccount.com
   DEPLOYER=mm-deployer@$PROJECT_ID.iam.gserviceaccount.com

   gcloud projects add-iam-policy-binding "$PROJECT_ID" \
     --member="serviceAccount:$DEPLOYER" --role=roles/run.admin
   gcloud projects add-iam-policy-binding "$PROJECT_ID" \
     --member="serviceAccount:$DEPLOYER" --role=roles/artifactregistry.writer
   gcloud iam service-accounts add-iam-policy-binding "$RUNTIME" \
     --member="serviceAccount:$DEPLOYER" --role=roles/iam.serviceAccountUser
   ```

   `mm-deployer` may deploy Cloud Run services, push images and run the service *as* `mm-runtime`;
   nothing else.

5. Let GitHub Actions of **this repository only** act as `mm-deployer` (Workload Identity
   Federation: GitHub proves who it is with a short-lived token; there is no key to leak):

   ```bash
   gcloud iam workload-identity-pools create github \
     --location=global --display-name="GitHub Actions"
   gcloud iam workload-identity-pools providers create-oidc github-repo \
     --location=global --workload-identity-pool=github \
     --display-name="meal-magician repo" \
     --issuer-uri="https://token.actions.githubusercontent.com" \
     --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository" \
     --attribute-condition="assertion.repository=='$REPO'"
   gcloud iam service-accounts add-iam-policy-binding "$DEPLOYER" \
     --role=roles/iam.workloadIdentityUser \
     --member="principalSet://iam.googleapis.com/projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/github/attribute.repository/$REPO"
   ```

6. The Google client secret, typed in hidden (it never lands in the shell history or on screen):

   ```bash
   read -rsp 'Google client secret: ' S && echo && \
     printf '%s' "$S" | gcloud secrets create google-client-secret --data-file=- && unset S
   gcloud secrets add-iam-policy-binding google-client-secret \
     --member="serviceAccount:$RUNTIME" --role=roles/secretmanager.secretAccessor
   ```

   Keep Cloud Shell open: part 5 adds the database password the same way.

## Part 4: Neon database (about 5 minutes)

1. Open <https://console.neon.tech/> and sign up (GitHub or Google). The **Free** plan is enough.
2. **Create project**: name `meal-magician`, Postgres **17**, region **AWS Europe Central 1
   (Frankfurt)**, database name `mealmagician`. **Create**.
3. On the project dashboard click **Connect**:
   - Database `mealmagician`, the default role (like `neondb_owner`).
   - Turn **Connection pooling off** (the host must *not* contain `-pooler`; Flyway and Spring
     Session need a direct connection).
   - Note the **host** (like `ep-cool-name-123456.eu-central-1.aws.neon.tech`), the **role** and
     the **password** (shown in the connection string, or **Roles → Reset password**).
4. Nothing else to do in Neon: the app's first start creates the tables and the `vector`
   extension itself (Flyway). Neon suspends the database after a few idle minutes on its own.
5. Optional, on your own machine: install the Neon CLI (`neon`, npm package `neonctl`, see
   <https://neon.com/docs/reference/neon-cli>) and run `neon auth` once. Like `gcloud`, it lets you
   look at the deployed side (projects, branches, connection details) from the terminal without
   opening the console; `task doctor` reports whether it is installed.

## Part 5: the database password into Secret Manager (1 minute)

Back in Cloud Shell (if it timed out, run part 3, step 1 again first):

```bash
RUNTIME=mm-runtime@$PROJECT_ID.iam.gserviceaccount.com
read -rsp 'Neon password: ' S && echo && \
  printf '%s' "$S" | gcloud secrets create db-password --data-file=- && unset S
gcloud secrets add-iam-policy-binding db-password \
  --member="serviceAccount:$RUNTIME" --role=roles/secretmanager.secretAccessor
```

## Part 6: GitHub (about 5 minutes)

1. Repo on GitHub → **Settings → Secrets and variables → Actions → Variables** tab → **New
   repository variable**, once per row (values are config, not secrets; no passwords here):

   | Name | Value |
   |---|---|
   | `GCP_PROJECT_ID` | the project id |
   | `GCP_PROJECT_NUMBER` | the project number |
   | `GCP_REGION` | `europe-west3` |
   | `GOOGLE_CLIENT_ID` | the OAuth client id (ends in `.apps.googleusercontent.com`) |
   | `MM_ADMIN_EMAILS` | your Google e-mail (comma-separate several) |
   | `DB_URL` | `jdbc:postgresql://<neon host>/mealmagician?sslmode=require` |
   | `DB_USERNAME` | the Neon role |
   | `BACKUP_BUCKET` | `meal-magician-backups` (the Cloud Storage bucket the backups go to) |

2. **Settings → General → Pull Requests**: tick **Allow auto-merge**.

## Part 7: local sign-in check (about 5 minutes)

1. In the repo root: `cp .env.example .env`, fill in `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`
   and `MM_ADMIN_EMAILS` (you, in your editor; agents never read `.env`).
2. `task serve`, open <http://localhost:8080/>, **Sign in with Google** with your admin account →
   the plan (or the households page on a first sign-in). In a private window, another Google account → a 403 page.
3. Optional, the full check (needs Docker): `task up && task serve:pg`, sign in, restart the app,
   reload → still signed in; then
   `docker compose exec postgres psql -U mealmagician -c "select email from app_user"` lists only you.

## Part 8 (optional): `gcloud` on your machine for agents

So an agent can read Cloud Run logs when a deploy fails, instead of asking you to copy them:
install the Google Cloud CLI (Arch: `google-cloud-cli` from the AUR), then in Claude Code
`! gcloud auth login` and `! gcloud config set project <project id>`. The agent still asks before
any change (CLAUDE.md); it uses this for reading logs and status.

## Part 9 (optional, #157 to #162): the AI assistant

The assistant (Gemini on Vertex AI, PLAN.md D32) is **off** until you do this. Off, the app needs
no Google AI setup at all, and `release.yml` passes no AI settings to Cloud Run. There is no API
key: the Cloud Run runtime account `mm-runtime` calls Vertex AI with its own identity.

1. **Enable the API** (once): `gcloud services enable aiplatform.googleapis.com --project <project id>`.
2. **Let the runtime account call it** (once):
   `gcloud projects add-iam-policy-binding <project id> --member serviceAccount:mm-runtime@<project id>.iam.gserviceaccount.com --role roles/aiplatform.user`.
3. **Set the GitHub variables** (Settings, Secrets and variables, Actions, Variables). The values
   below are what the spike of #157 verified with real calls on 2026-11-04. The chat model is
   provisional until you have read the eval report (step 3a) and signed it off as PLAN.md D33; Gemini model ids and prices change, so check the sources in
   [[References]] before you copy them.

   | Name | Value |
   |---|---|
   | `AI_ENABLED` | `true` (anything else, or unset, keeps the assistant off) |
   | `AI_LOCATION` | `europe-west3` (Frankfurt: the chat model and the embeddings are both served there; the `eu` multi-region is not usable by the client, see #183) |
   | `AI_CHAT_MODEL` | `gemini-3.5-flash` (or `gemini-3.5-flash-lite`, about a fifth of the price) |
   | `AI_EMBEDDING_MODEL` | `gemini-embedding-001` |
   | `AI_EMBEDDING_LOCATION` | `europe-west3` (this model is not offered in the `eu` multi-region; leave unset to use `AI_LOCATION`) |
   | `AI_PRICE_IN` | USD per million input tokens of the chat model, for example `1.65` |
   | `AI_PRICE_OUT` | USD per million output tokens, for example `9.90` |
   | `AI_MONTHLY_CAP_USD` | optional: the monthly cap per household in USD, for example `10`; unset keeps the app's default of `10.00`. Read at deploy time, so a change takes effect with the next release |

   The project is `GCP_PROJECT_ID`. The monthly cap per household is `mm.ai.monthly-cap-usd` (default
   `10.00`); the `AI_MONTHLY_CAP_USD` variable sets it for the deployed service, as `MM_AI_MONTHLY_CAP_USD`.

   **3a. Run the eval before you switch it on (your own login, costs money).** On your machine, after
   `gcloud auth application-default login`, run `task ai:eval -- --models <model>,<second model>` with
   `--price-in` and `--price-out` per model (see [[AI Assistant]] for the full command, the variables it
   reads and what the checks are). It uses Docker and an invented household, never the real database.
   Expect cents to a few dollars; `--budget-usd` stops a model at its limit (default 2.00). Read
   `build/eval/<timestamp>.md`, choose the model, and have D33 in PLAN.md record it. Check first that
   the second model is offered in your region ([[References]], the locations page). The agent only
   delivers the tool; reading the report and choosing is yours.
4. **Deploy.** With `AI_ENABLED=true` and a setting missing, the app **refuses to start** and the
   error names the missing variable (`ProductionConfigGuard`). Setting `AI_ENABLED` back to anything
   else and releasing again switches the assistant off.
5. **Where to read what it costs:** the app's own tally is the `assistant_usage` table (tokens and
   micro-USD per household and month). Google's bill is in the Cloud Console under Billing, report
   filtered to the service "Vertex AI". The cap is the app's guard only: **Vertex AI has no hard
   billing cap**, so keep the budget alert from part 1 and a low cap.

Run it locally once to see it work (the app itself, not the eval): `gcloud auth application-default login`, then start the app with
`MM_AI_ENABLED=true AI_PROJECT_ID=<project id> AI_LOCATION=europe-west3 AI_CHAT_MODEL=... AI_EMBEDDING_MODEL=...
AI_EMBEDDING_LOCATION=europe-west3 AI_PRICE_IN=... AI_PRICE_OUT=...` (see `.env.example`).

## Part 10 (optional, #197 to #206): recipe files from Google Drive

Recipe files from Google Drive (PLAN.md D34) are **off** until you do this. Off, the app needs no
Drive setup and `release.yml` passes nothing to Cloud Run. There is no key: the Cloud Run runtime
account `mm-runtime` reads Drive with its own identity, and the app only reads names and other
metadata. The content of a file is read only when a person asks for it ("Fill in from the recipe", #231). What people see and do in the app is on [[Recipes]].

1. **Enable the API** (once): `gcloud services enable drive.googleapis.com --project <project id>`.
2. **Share the recipe folder** in Google Drive with `mm-runtime@<project id>.iam.gserviceaccount.com`
   as **Viewer**, with "Notify people" unticked. "Anyone with the link" is not needed. No key and no
   extra IAM role are needed.
3. **Wait a few minutes** before connecting the folder in the app: Drive needs time to pass a new
   share on to the files. Until then the folder answers but lists no files, and the app does not
   keep an empty list for long (one minute), so a refresh a little later shows the files.
4. **Set the GitHub variable** `RECIPES_ENABLED` to `true` (anything else, or unset, keeps the
   feature off). `release.yml` then passes `MM_RECIPES_ENABLED=true` and `MM_RECIPES_ACCOUNT` (the
   address from step 2) to Cloud Run. With the variable `true` and the account missing the app
   **refuses to start** and the error names it (`ProductionConfigGuard`).
5. **In the app:** the household owner opens Household, finds the "Recipe folder" card and pastes the folder's link.
   Only a folder whose Drive owner is the person connecting is accepted, and each folder can belong
   to one household only. Members search and link files; the file list is kept in memory for 10
   minutes (a Refresh button reloads it).

Locally, without Google: start with the `fake-drive` profile (`SPRING_PROFILES_ACTIVE=dev,fake-drive`)
and connect `fakefolder-alpha`. To use the real Drive on your machine: `gcloud auth
application-default login`, share the folder with the address your login shows and set
`MM_RECIPES_ENABLED=true` and `MM_RECIPES_ACCOUNT` (see `.env.example`).

## When you are done

Tell the agent "setup done" plus the result of part 7 (no values). Nothing else is needed from you
until the first deploy (#18), when you sign in once on the project-number `run.app` address (`https://meal-magician-<PROJECT_NUMBER>.europe-west3.run.app`,
not the hashed one), from a phone if you like.

## Deploys (for #17/#18)

`release.yml` (#18, automatic since #51) starts by itself when CI succeeds on `main`, unless the
merge changed only documentation or CI configuration. The version is the next patch after the
latest `vX.Y.Z` tag; put the label `release:minor` or `release:major` on the PR to raise the
other parts. To release by hand (or redeploy) use **Actions → Release → Run workflow** with a
version, for example `0.2.0`, or a `bump`, or `gh workflow run release.yml -f version=0.2.0`.
A failed run leaves no tag. If it failed before the deploy step, the previous revision keeps serving;
if the health or smoke check failed, the **new revision already serves**, so fix and re-run, or roll back
with `gcloud run services update-traffic meal-magician --region europe-west3 --to-revisions=<previous revision>=100`.
The workflow authenticates with `google-github-actions/auth` (provider
`projects/$GCP_PROJECT_NUMBER/locations/global/workloadIdentityPools/github/providers/github-repo`,
service account `mm-deployer@$GCP_PROJECT_ID.iam.gserviceaccount.com`), pushes
`europe-west3-docker.pkg.dev/$GCP_PROJECT_ID/meal-magician/app:<version>` and runs
`gcloud run deploy meal-magician` with: `--service-account mm-runtime@…`, `--min-instances 0`,
`--max-instances 1`, `--memory 1Gi` (512 Mi is tight for a JVM with `MaxRAMPercentage=75`),
`--cpu-boost`, `--port 8080`, `--allow-unauthenticated` (the app does its own
sign-in), env vars `SPRING_PROFILES_ACTIVE=prod`, `SPRING_DATASOURCE_URL`, `_USERNAME`,
`GOOGLE_CLIENT_ID`, `MM_ADMIN_EMAILS`, `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75 -XX:TieredStopAtLevel=1` (the same flags as in the Dockerfile), and
`--set-secrets GOOGLE_CLIENT_SECRET=google-client-secret:latest,SPRING_DATASOURCE_PASSWORD=db-password:latest`.
It then polls `/actuator/health` (16 tries, 15 s apart: the first request wakes the app and Neon
and Flyway creates the tables) and runs the smoke test (below). Before building, the workflow checks that the version is
`X.Y.Z`, that the tag does not exist yet and that `Lint & test`, `Migrations (Postgres)` and
`E2E` are green on the commit. The tag `vX.Y.Z` (on a commit that only changes the version in
`build.gradle.kts`) is pushed last, after a healthy deploy that passed the smoke test, and a
GitHub Release with generated notes follows. Because every code merge is now a production deploy, keep migrations
expand/contract (the previous release must still run on the new schema).

The workflow has run: **v0.1.0** was released on 2026-11-01 (the first attempt failed because the
`@` in the admin emails clashed with the env-var delimiter, which is now `|`). If a run fails, `gcloud run services logs read meal-magician --region
europe-west3` shows why; the usual causes are a missing GitHub variable (the step prints an
empty value), a missing IAM right or a wrong `DB_URL`.

## Smoke test after a deploy (#58)

A healthy `/actuator/health` does not prove the page people see works, so `release.yml` runs
`task smoke -- <service url>` (`scripts/smoke.sh`) between the health poll and the tag push. It
needs no credentials and no sign-in; it only fetches public pages, once per release (never on a
timer, so Cloud Run and Neon still scale to zero). Each check prints `PASS` or `FAIL`; one failure
fails the run, so **no tag and no GitHub Release** are created for that version (the new revision
already serves traffic, as with a failed health poll: roll back as described under "Deploys" or fix
forward and re-run). The checks:

| Check | Passes when |
|---|---|
| health | `/actuator/health` answers 200 with `"status":"UP"` (retried for about a minute for a cold start) |
| login | `/` ends on `/login` with 200 and the page has the "Sign in with Google" link |
| protected | `/households` redirects an anonymous visitor to `/login` instead of answering 200 |
| headers | the login page and that redirect carry a CSP without `unsafe-inline` / `unsafe-eval` and with `frame-ancestors 'none'`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: same-origin`, `X-Frame-Options: DENY`, and (https only) `Strict-Transport-Security` |
| static | `/css/app.css`, `/manifest.webmanifest` and `/sw.js` answer 200 with a body |
| no 5xx | none of those requests got a server error |

Run it yourself against any running instance, for example the local image
(`docker run --rm -p 8080:8080 -e SPRING_PROFILES_ACTIVE=dev meal-magician`, then
`task smoke -- http://localhost:8080`) or the live service
(`task smoke -- https://meal-magician-<PROJECT_NUMBER>.europe-west3.run.app`). Exit status 0 means
every check passed, 1 a check failed, 2 a missing or invalid URL. It cannot check signing in
with Google (that cannot be automated); the sign-in on a phone stays a manual check.

## Monthly security check

Ubuntu's security updates get into the app only when its image is built, and that happens only for a
release. So `image-check.yml` (#215) scans the image that is live on the 1st of every month. It uses
the rules of the CI gate: only problems rated high or critical that have a fix.

- **Nothing found:** nothing happens, and an issue left open from an earlier check is closed.
- **Something found:** it builds a trial image from `main`, scans that as well, and opens an issue
  assigned to the repo owner. GitHub sends the e-mail (**Settings → Notifications** on your GitHub
  account must allow it). The issue says whether a release is enough (**Actions → Release → Run
  workflow**) or whether a Dependabot pull request has to be merged first. While the issue is open, the
  next check adds a comment to it. If the trial image cannot be built, you still get the issue; it then
  asks you to run the check again.

The check never releases anything, and it does not wake the app or the database. The repo is
public, so the issue and the log only say how many problems there are; the details are in the
**Security** tab. The log does show the Google Cloud project id, as the log of every release does. It is
a name, not a password: nobody can sign in with it.

To check now: **Actions → Image check → Run workflow**. With a version, for example `1.0.12`, it tries
the check on that release instead, and the issue says that it is a trial.

**If the repo is quiet for 60 days, GitHub switches the schedule off.** It does that to every public
repo, and the workflow does not try to get around it. GitHub usually sends an e-mail about it, and
**Actions → Image check** shows a banner; press **Enable workflow** there. If the check itself fails,
GitHub reports the failed run by e-mail too.

## Scale to zero

- Cloud Run: min instances 0, so no instance runs (or costs) between requests; the first request
  after idle pays the cold start. The image's AOT cache makes the app itself start in about
  1.3-1.6 s on a laptop (2.9 s without the cache); on Cloud Run the first
  start of v0.1.0 took 6.7 s, but that included Flyway creating the schema on Neon for the first
  time. A typical cold start took 16 s (median of 20 on v1.0.12); the effect of the two changes made
  since (#210, #211) is not measured yet (D17).
- Neon: suspends the compute after ~5 idle minutes; the first query wakes it (well under a second).
- If either never goes idle: look for outbound traffic (Hikari idle connections, telemetry, a
  monitor pinging the app).

## Backups

Neon's Free plan keeps a point-in-time restore window of only about 6 hours, so it covers a
mistake noticed the same day and nothing more. **It is the only protection today:** the real backups
are planned (#62, #154) but not running, because the owner postponed the setup. Once they run,
`db-backup.yml` dumps the database every night as a read-only role, test-restores the dump and
uploads it (a plain `.dump` file; see "Why the backups are not encrypted" on the wiki page below) to the Cloud Storage bucket `meal-magician-backups` (`europe-west3`) through the
create-only service account `mm-backup-writer`, and takes one more copy before each release.

Everything about them, written for someone who has never seen the setup, is on the wiki page
[[Backup and Restore]]: what is and is not backed up, where the files are and how long they
stay, your one-time steps (the read-only Neon role, the `BACKUP_BUCKET` variable, the Google Cloud setup
script `scripts/backup-gcp-setup.sh`), the three restore recipes (`task db:restore`) and what to do
when the "no backup for two days" alert e-mail arrives. Do those one-time steps once, after the
first deploy (parts 1 to 6 of this page).

## Rotating a secret

```bash
read -rsp 'New value: ' S && echo && \
  printf '%s' "$S" | gcloud secrets versions add google-client-secret --data-file=- && unset S
```

(or `db-password`), then redeploy (re-run the release workflow); delete the old Google secret on
the OAuth client. Update `.env` too for the Google one.

## Cost

Note the monthly bill after the first full month (expected: $0 or cents). The budget alert e-mails
at $2.50 / $4.50 / $5.

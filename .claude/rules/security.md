---
paths:
  - "src/main/java/**/identity/**"
  - "src/main/java/**/household/**"
  - "src/main/java/**/sharing/**"
  - "src/main/java/**/config/**"
---

# Security: sign-in, allowlist, invites, tenancy

- Sign-in is Spring Security `oauth2Login` with Google (OIDC, scopes `openid email profile`).
  Identify users by the OIDC `sub`, not the email; store the verified email for allowlist checks
  and require `email_verified=true`.
- **Allowlist (PLAN.md D6):** after sign-in, the email must be in `allowed_email` or in
  `MM_ADMIN_EMAILS`; otherwise 403 and **no** `app_user` row is created. Admin emails are
  instance admins.
- **Allowlist admin page (#45):** `/admin/allowlist`, guarded by `SecurityConfig.ADMIN_PATHS`
  (`hasRole("ADMIN")`: 403 for a non-admin), not by checks in the controller. Any new `/admin/**`
  page is covered by that one rule. `AllowlistAdminService` is package-private and does not check
  the caller. Bootstrap admins can be listed but never removed. Removing an address deletes the
  live sessions of the person behind it in the same transaction (#59): `AllowlistAdminService`
  maps the address to its `app_user` rows, then deletes every session whose principal name is
  their Google `sub` (`FindByIndexNameSessionRepository.findByPrincipalName`). Their next request
  goes to sign-in. Other people's sessions are not read. A removal of an address that is not on
  the list still ends those sessions, which cleans up removals made before #59. Keep the principal
  name = `sub` (`OidcUser.getName()`): a change there breaks the lookup, and
  `AllowlistRemovalEndsSessionsTest` would fail.
- **Invites (D9):** email-bound; creating one adds the email to the allowlist (source `INVITE`).
  Store only the SHA-256 hash of the code (generated with `SecureRandom`, ≥ 128 bits); check
  expiry, revocation and that the signed-in email matches. Share links follow the same token rules.
  `household.InviteService` does it; a single use is a guarded `UPDATE` (check its row count), never
  read-then-write. `/join/<code>` is not public: it needs sign-in, and opening it must not use the
  invite up (joining is a POST).
- **Share links (D28, #125):** a read-only link to one household and one ISO week. The token is
  made by `shared.security.TokenCodes` (also used by `CodeHasher`): 256 bits from `SecureRandom`,
  43 base64url characters; only the SHA-256 hex is stored (`share_link.token_hash`) and the raw
  token is returned once, in `sharing.CreatedShareLink`, never logged and never in an exception
  message. Expiry is 1, 7 (default) or 30 days; a link is active only while `revoked_at IS NULL AND
  expires_at > now`, which the lookup query itself checks; at most 10 active per household
  (`ShareLimitException`, 422), counted and inserted under the household row lock
  (`HouseholdService.requireForUpdate`) so two simultaneous creates cannot both pass; expired rows older than 30 days are purged when a link is created.
  - **404 for everything:** `ShareLinkService.open(token)` returns `Optional.empty()` for a
    malformed (checked with `TokenCodes.isWellFormed`, before the database), unknown, expired or
    revoked token, and the public route must answer all four with one identical 404. Management
    methods are membership-checked and household-scoped; another household's link id gives
    `ShareLinkNotFoundException` (404).
  - **No write on the public path:** `open` is read-only. The table has no `last_viewed_at` and no
    `version`; do not add either. Revoke is a guarded `UPDATE` whose row count is ignored, so
    revoking twice is a no-op.
  - **Narrow unchecked readers:** the public read goes through `planning.SharedWeekReader` and
    `catalog.MealNameLookup`, which skip the membership check on purpose (see `java-modules.md`).
    `SharedWeek` holds only dates, slot types, meal names and occasion names. A new field on it
    is a privacy decision: ask the owner first.
  - **Management routes vs the public route (#131):** the members' side is `ShareController`
    under `/plan/share` (GET, POST, POST `/{linkId}/revoke`) and `GET /plan/print`. They sit behind
    the normal sign-in, take a `CurrentHousehold` and are registered in `TenantEndpoints`; any
    member may use them. `GET /share/{token}` stays the only unauthenticated business route.
  - **Show-once rule:** the raw token is in the body of the one response that creates the link,
    which carries `Cache-Control: no-store`. It never goes into a redirect URL, a flash value, the
    session, a header or a log line; the list and revoke responses hold neither the token nor its
    hash. Print shows slot notes, so it uses the checked services and is members-only; the public
    page has no notes.
- **Recipe folders from Google Drive (D34, #199):** all households share their folders with the
  **same** app account (`mm-runtime`), so a Drive answer is never household-safe by itself.
  - **Isolation:** the file list (`recipes.internal.RecipeIndex`) is built per household by walking
    from that household's own connected folder. Text matches from Google cover every folder the
    account can see, so `RecipeRanking.byText` drops any id that is not in the household's list;
    a new search path must do the same. Never return a Drive answer straight to a page or, for the
    assistant's recipe search (#229), to the model.
  - **Ownership check:** only the household owner connects a folder, and only a folder whose Drive
    owner is that person (addresses compared trimmed and ignoring case; `FolderProblem.NOT_YOURS`),
    otherwise anyone who knew a folder's link could list its file names. A plain member gets 403
    (`OwnerOnlyException`); a folder connected to another household is `TAKEN` (unique key).
  - **The one client:** `GoogleDriveGateway` only sends `GET` to `/drive/v3/files` and
    `/drive/v3/files/{id}` with the `drive.readonly` scope. Only `content` reads what is in a
    file (`alt=media`, `/export`), for `RecipeService.read`: one file, when a person asks (#231), after the
    check that it is in the household's own list, at most 10 MB, never stored or logged. Word files are
    untrusted archives (`WordText` limits entries and size and refuses a DTD). A recipe can hold
    text written to steer the model, so the meal form's call has **no tools**; the chat gets the text only
    next to tools that read the household's own data. Never give it a tool that writes. The token is the runtime account's own (no key). Search text goes to
    Google inside the query (escaped).
  - **Privacy:** file names, search text, folder ids and addresses are never logged and never put in
    an exception message (a Drive failure is `RecipesUnavailableException` with the status at
    most). A failed Drive never reads as "nothing found" or "file missing": `FileState.UNKNOWN`.
  - **Fail closed in prod:** `ProductionConfigGuard` refuses `fake-drive`, and `mm.recipes.enabled`
    without `MM_RECIPES_ACCOUNT`.
- **Tenancy (D8):** another household's data → 404; owner-only action by a member → 403.
  The current household comes from the session and is re-checked against membership on every request
  (`household.internal.CurrentHouseholdResolver`; controllers declare a `CurrentHousehold` parameter
  and pass `id()` to every repository call). `HouseholdService` methods take the person's id and
  throw `HouseholdNotFoundException` (404) or `OwnerOnlyException` (403) themselves.
- **Members (#43):** `household.MemberService` removes, leaves and hands over. Anything that can
  change who is in charge locks the household row first (`HouseholdRepository.findForUpdate`) and
  checks the caller's role afterwards; the last owner cannot leave. A removed person loses access
  because the resolver re-checks membership on every request, so never cache the role beyond one
  request.
- Sessions: Spring Session JDBC; cookie `Secure`, `HttpOnly`, `SameSite=Lax`. CSRF on; htmx
  sends the token from a `<meta>` tag as a header.
- htmx + expired session: return `HX-Redirect` to the login URL instead of a 302 into a fragment.
- Headers: CSP without `unsafe-inline` / `unsafe-eval` (use Alpine's CSP build), `frame-ancestors 'none'`,
  `Referrer-Policy: same-origin`, HSTS in prod.
  The CSP, `X-Content-Type-Options` and `Referrer-Policy` come from `shared.web.SecurityHeadersFilter`,
  a filter ordered *before* the Spring Security chain so that login redirects and 401/403 answers
  carry them too; Spring Security adds `X-Frame-Options: DENY` and HSTS (on HTTPS). The CSRF token
  reaches the layout through the `CsrfMetaSource` bean in `identity.internal.SecurityConfig`.
- **Fail closed in prod:** the `prod` profile refuses to start without the Google client,
  `MM_ADMIN_EMAILS`, a Postgres datasource and `server.forward-headers-strategy=framework`.
- Never log tokens, invite codes, session ids or full emails at INFO; secrets only via env
  (Secret Manager / GitHub secrets).
- Where it lives: `identity/internal/SecurityConfig` (the one filter chain and `PUBLIC_PATHS`),
  `AllowlistedOidcUserService` (the allowlist gate), `ProductionConfigGuard` (a
  `BeanFactoryPostProcessor`, so it fails before Flyway or the datasource start). Controllers get
  the person with `@AuthenticationPrincipal SignedInUser` (public API of `identity`).
- Spring Security gotcha: an explicit `exceptionHandling().authenticationEntryPoint(...)` overrides
  every `defaultAuthenticationEntryPointFor(...)` mapping, which silently disables the htmx
  `HX-Redirect` rule. Register entry points only as mappings.
- **Public files never open the session (#212).** A session is a database row, and signing in gives it a
  new id; a file request that overlaps and writes the row back restores the old id, which signs the
  person out again. Spring MVC did that on every request in two places, both off: flash attributes
  (`NoFlashMapManager`; do not use `RedirectAttributes`) and
  `spring.mvc.publish-request-handled-events`. `PublicRequestsLeaveTheSessionAloneTest` checks it.
- Session clean-up is not scheduled (D11): `SessionCleanupOnSignIn` deletes expired sessions at
  sign-in. `SessionStoreTests` fails if a timer ever appears.
- `/starting` (#212) is public for GET only (`PUBLIC_GET_PATHS`): every browser keeps a copy, so it must
  hold nothing about anybody and start no session (`csrfMetaSource` gives it no token;
  `StartingPageTests`).
- **A new static folder must be added to `PUBLIC_PATHS`** (`/css`, `/js`, `/icons`, `/fonts`, …).
  Spring Security remembers the last request it turned away and redirects there after sign-in, so
  a font or image requested by the login page would send the person to that file instead of `/`
  (it broke the sign-in E2E tests in #64). `SecurityRulesTests.everyStaticFileIsServedWithoutSigningIn`
  requests every file under `static/` anonymously and fails on a redirect.
- A test walks every mapped endpoint and fails if any non-public one is reachable anonymously;
  keep the public list (`/login`, static assets, `/actuator/health`) explicit. `/join/**` is not on it.
- **Share route (#129, D28):** `GET /share/{token}` (`sharing.internal.PublicShareController`) is the
  only unauthenticated business route, so it has the narrowest possible rule: `SecurityConfig.PUBLIC_GET_PATHS`
  = `/share/{token:[A-Za-z0-9_-]+}`, GET only. Never `/share/**` (it would open `/share/x/y` and
  everything added under `/share/` later). Never plain `/share/*` either: Spring Security's `*`
  matches `x.json`, which the tests caught. `/share/x/`, `/share/x.json`, `/share/x/y`, `/share` and
  any POST must redirect to sign-in (`SecurityRulesTests`). `EveryEndpointNeedsSignInTests` takes
  the GET-only list as a second argument. `/robots.txt` is in `PUBLIC_PATHS` (disallows everything).
  - The route writes nothing: no counter, no session, no cookie, no CSRF token. The `csrfMetaSource`
    lambda returns `null` for `/share/`, because reading the CSRF token creates a session;
    `PublicSharePagesTest` checks the `spring_session` row count and `Set-Cookie`.
  - Throttle first (`shared.security.RateLimiter`, one global window, 120 a minute, 429 with
    `Retry-After`). It is global because `getRemoteAddr()` is Cloud Run's proxy and
    `ForwardedHeaderFilter` does not change it; never trust `X-Forwarded-For` for it. Per-address
    limiting is Phase 6.
  - One 404 for malformed, unknown, expired and revoked tokens: one template (`sharing/not_found`),
    one code path, identical headers. A malformed token (`TokenCodes.isWellFormed`) never reaches
    the database. Do not add a reason to the answer.
  - Headers are set by the controller before anything is written, on 200, 404 and 429 alike:
    `X-Robots-Tag: noindex, nofollow, noarchive`, `Referrer-Policy: no-referrer` (it replaces the
    `same-origin` that `SecurityHeadersFilter` wrote), `Cache-Control: no-store`.
  - The page shows only what `planning.SharedWeekReader` returns. The token is never logged (a
    test captures the log), never put in the model, never rendered, never in a query string or
    header. `sw.js` never matches `/share/`.
  - Cloud Run's own request log contains the path, so `/share/<token>` appears in it. Accepted by
    the owner (D28): only the owner reads the logs, and links expire and can be revoked. A Cloud
    Logging exclusion for `/share/` is a Google Cloud change and needs the owner's OK first.

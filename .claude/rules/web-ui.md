---
paths:
  - "src/main/jte/**"
  - "src/main/resources/static/**"
  - "src/main/resources/messages*.properties"
  - "src/main/css/**"
---

# Web UI: JTE, htmx, Alpine, Tailwind, i18n, PWA

> The design system (tokens, components, shell) is specified in `plan-ui-redesign.md`; this file
> is the rules for what was built.

- **Mobile-first.** Design for a ~375 px phone first, then enhance for tablet/desktop
  (`md:`/`lg:`). The week view is a list of days on phone and a table from `lg` (1024 px). Touch targets ≥ 44 px.
- **JTE** templates are precompiled; layouts in `src/main/jte/layout/`, one folder per module,
  fragments named `_*.jte`. Pass typed view-model records, never entities.
- **htmx** for interactivity: forms post with `hx-post`, the server returns the updated fragment;
  use `hx-target`/`hx-swap` explicitly. Show conflicts (optimistic locking) and validation
  errors inside the fragment. No JSON APIs for the UI.
- **Alpine.js (CSP build)** only for local UI state (menus, dialogs, toggles). No inline
  `<script>` and no inline event handlers — the CSP forbids them.
- **Tailwind v4** via the standalone CLI, configured in CSS (`src/main/css/app.css`: `@theme`,
  `@source`; no `tailwind.config.js`). `task serve` watches; the Gradle build (`tailwindBuild`)
  minifies. The output `static/css/app.css` is generated and ignored by Git: don't edit it.
  Class names are only found in `src/main/jte` and `static/js/app.js`, so write them out in
  full (no `"bg-" + color`).
- **Colours and fonts (R1, #64):** use the design tokens (`bg-surface`, `text-ink`,
  `border-outline`, `bg-brand`, `text-slot-ink`, `shadow-sticker-2`), never a raw palette class
  such as `stone-*` or `green-*` in new code. The `--mm-*` values live in `app.css`, per theme,
  and `ContrastTokensTest` checks every Appendix C pair in both themes, so a new token pair
  needs a row there. Fonts are self-hosted in `static/fonts/` (see its `FONTS.md`); a new font
  file needs its licence text and hash there, and a `@font-face` in `app.css`. Headings use
  `--font-display` = Baloo 2 (it has ő/ű, so one family draws a heading), then Nunito as a
  safety net, then the system faces; never name a web font there that is not hosted
  (`FontFallbackTest` checks). Neither font has `tnum`, so do not rely on `tabular-nums`. The old green `brand-50…800` scale is gone (R5d):
  `UiGuardTest` fails on a `brand-<digit>` or `stone-` class, or a raw palette colour (`bg-white`,
  `text-red-600`), in any template or `app.js`, and on the old scale in `app.css`.
- **CSP (`SecurityHeadersFilter`):** no inline `<script>`, no `onclick=`-style handlers, no
  `style=` attributes, no CDN. Alpine's CSP build only understands names, so write
  `x-data="menu"` / `x-on:click="toggle"` and register `Alpine.data("menu", ...)` in
  `static/js/app.js`. `UiGuardTest` checks the templates. Vendored scripts and their SHA-256 are
  listed in `static/js/VENDORED.md`.
- Accessibility: semantic HTML, labels on inputs, visible focus, sufficient contrast.
- **Templates and `ViewContext`:** every template declares `@param ViewContext ctx` (translations,
  CSRF token; `ViewContextAdvice` adds it to every model) and wraps pages in
  `@template.layout.base(ctx = ctx, title = ..., content = @`...`)`. A URL that serves a page and
  a fragment returns `Htmx.view(request, response, "x/_fragment", "x/page")` (adds `Vary`).
- **Form posts:** success ends with `Htmx.redirect(request, response, url)` (`HX-Redirect` for htmx,
  `303` otherwise; never a plain 302, which htmx would swap into the form). A rejected form returns
  its own fragment with 422 (409 for an `@Version` conflict).
- **htmx errors:** error responses are swapped (`htmx-config` meta in the layout); the server
  sends `HX-Retarget: #error-slot`. A 401/403 to htmx sends the whole page to `/` (`app.js`).
- **i18n (D14):** every visible string uses `ctx.t("key")` (`shared.i18n.Messages`) from
  `messages_hu.properties` (default) and `messages_en.properties`; both files must have the same
  keys (a test checks it, and another fails on hard-coded text in templates). Dates via the
  locale's formatter; weeks start Monday. The language is the cookie `mm_lang`, set by
  `POST /language` (`lang=hu|en`, CSRF-protected, public; per user in the DB too, #79 and #83), never
  a GET link; the browser's `Accept-Language` is ignored on purpose. Brand names and `HU`/`EN` come from the bundles too.
- **PWA (D5):** `manifest.webmanifest`, icons (`favicon.svg`, 192/512, maskable; `scripts/generate-icons.py` draws them), `sw.js` that only caches
  static assets — no offline data, never cache HTML pages with user data. The one page it keeps is
  `/starting` (next bullet). The manifest is served
  by `ManifestController` (Tomcat does not know `.webmanifest`). `sw.js` must never match `/share/`
  (D28; `PwaAssetsTest` checks). The install hint (#126) is `layout/_install_hint.jte` plus
  `static/js/install-hint.js` (loaded before Alpine); it binds plain properties only and keeps
  one `localStorage` key, `mm_install_dismissed`, in try/catch.
- **"Starting up" page (#212):** `sw.js` shows its copy of `GET /starting` (`starting/page.jte`,
  `static/js/starting.js`) when a page load gets no answer within 2 s, or a 5xx/429 **without our
  `Content-Security-Policy` header** (that is Cloud Run's own error; the app's error pages carry the
  header and are shown as they are). The page polls `/actuator/health` for at most 90 s, then reloads
  the wanted address. Keep it free of person, household, CSRF token and cookies. It holds both
  languages; `sw-register.js` notes the last one in `localStorage` (`mm_last_language`). `NEVER_STARTING`
  excludes `/share/` and the sign-in round trip. **After changing the page, its script or its texts,
  raise `CACHE` in `sw.js`**, and list every file it loads in `STARTING_FILES`. A GET must stay free of
  side effects, because the address can be loaded twice. `StartingPageE2ETest` plays a sleeping server.
- **Public share page (#129, D28):** `layout/bare.jte` is the frame of `GET /share/{token}`, for a
  visitor with no session. It has no manifest, no `sw-register`, no htmx, no CSRF `<meta>`, no
  language form, no household or person, a fixed light theme and `<meta name="robots">`; it loads
  only `app.js` and the Alpine CSP build. **The public page has no form and no CSRF token**: a
  token or a form would need a session, and the route writes nothing. The Print button is the only
  control (`x-data="printPage"`, `print:hidden`). `sharing/week.jte` + `_days.jte` draw seven day
  blocks (two columns from `md` and on paper), listing only the meal types that hold a meal and a
  dash for an empty day (D30); `sharing/not_found.jte` is the single refusal page (404 and 429).
  The page model (`SharedWeekPage`, `SharedDay`) is the only data a template sees.
- **Print page and share sheet (#131, D28, D29):** `GET /plan/print` is `sharing/print.jte` on
  `layout/bare.jte` (pass `showFooter = false`: the footer sentence is about share links) and the
  same `sharing/_days.jte` as the public page; `showNotes = true` there, `false` on the public
  page, whose model holds no notes. Its Print button and Back link are `print:hidden`. The share
  sheet is the page-level `share-sheet` in `plan/week.jte`, opened by `#plan-share-week` in
  `plan/_week.jte` (inside `#plan-week`, so the link follows the stepper). Its content
  `sharing/_share.jte` swaps itself (`#share-panel`); the list `sharing/_share_list.jte` is
  `#share-links`, and the Revoke `ui/_confirm` sits inside it, so the response swaps the whole
  section and the dialog goes with it. The new link (`_share_created.jte`) is a read-only input
  plus a Copy button, driven by the Alpine **`clipboard`** component in `app.js`
  (`x-ref="field"` is the input, `x-ref="status"` carries `data-copied` for the live region; it
  uses `navigator.clipboard` and falls back to selecting the input). It is shown once, so that
  response is `Cache-Control: no-store`.
- **Design-system components (`ui/`, R2a):** `ui/_icon.jte` draws the icons, and its names are
  the enum `shared.web.IconName` (a typo is a compile error; add an icon there and as an
  `@elseif` branch). `ui/_button.jte` takes `variant` (primary, secondary, ghost, danger),
  `size` (sm, md, lg, icon), `busy` (spinner, `aria-busy`, disabled) and `attrs`, a `Map` of
  extra attributes such as `hx-post`; pass `Map.of()` for none. JTE allows no `@for` or `@if` in
  attribute names, so the map goes through `HtmlAttributes.render` (escapes values, refuses odd
  names). Do not pass raw attribute text in a content block: `UiGuardTest` reads it as visible
  text. An icon-only button keeps an `sr-only` label from `ctx.t`. A link that looks like a button
  (sign in, back home, and `meal/_link_button` in the meal pages) is an `<a>` with the button's
  classes written out, because `ui/_button` always renders a `<button>`. `ui/_fab.jte` is the add
  button (`floating` pins it above the phone's tab bar). Classes are written out in full in
  these fragments. The style guide `/dev/ui` (`shared.web.DevUiController`, dev profile only, not
  in `PUBLIC_PATHS`, so it needs a sign-in) shows every icon and button state; a new component
  adds its section to `dev/ui.jte` or to a `dev/_<section>.jte` fragment, never a second page.
- **Form components (`ui/`, R2c):** `ui/_field.jte` (the label is always visible; `hint` is a
  help sentence; `error` is an already translated message that sets `aria-invalid`, the red
  border and an alert icon), `ui/_select.jte` (a native `<select>` whose `options` are
  `FormOption` records), `ui/_search.jte` (a pill with a visually hidden label and no error
  state) and `ui/_segmented.jte` (a `role="tablist"` of `SegmentOption` links). Never write
  `aria-describedby` or `hx-get` by hand: `HtmlAttributes.describedBy` and
  `HtmlAttributes.htmxFetch` build them, and the fragments pass the result through
  `$unsafe{HtmlAttributes.render(...)}`. An inline conditional inside `$unsafe{...}` in a tag
  did not compile in JTE 3.2 (the parser rejected it), so put the condition in a helper. A rejected form returns the same fragment with 422,
  the message in `error` and the typed value (or the chosen option) passed back. Callers pass
  translated text from `ctx.t`; the components carry no text of their own. The style guide
  `dev/_forms.jte` shows every state.
- **Combobox (`ui/_combobox`, #156):** a multi-select with chips for the ingredients on the meal
  form (WAI-ARIA "Combobox with listbox popup": the input is `role="combobox"` with `aria-expanded`,
  `aria-controls`, `aria-autocomplete="list"`, `aria-activedescendant`; the list is a `role="listbox"`
  of `role="option"` rows). Parameters: `id`, `name`, `label`, `hint`, `placeholder`, `chosenLabel`,
  `removeLabel` (translated text with `{0}`, pass `ctx.t(key, "{0}")`), `searchUrl`, `selected` (a
  `List<ComboChip>`: `value` is posted, `label` is shown; `ComboChip.ofAll(texts)` when they are the
  same), `allowNew`, `include`, `error`; texts come from the caller. **`allowNew = false` (#203)**
  makes it strict (`data-strict`): only a listed row can be chosen (rows carry `data-value` and
  `data-label`), typed text that matches no row does nothing and Enter never submits the form while
  text is typed; values are compared exactly, not folded. `include` is an htmx selector (or `null`)
  of one more field sent with each search, never the whole form (the recipe picker sends
  `#meal-name`). A root `data-submit` (a form around the component) makes choosing a row post that
  form instead of adding a chip: the "Add recipe" sheet of the meal page. **The chips live in the DOM, not in script state:** each is a
  `ui/_combobox_chip` `<li>` with a hidden `<input name=…>` (repeated), so a form post and a 422
  re-render carry them; read them with `request.getParameterValues`, not a `List<String>` parameter
  (Spring splits a single value at commas). The Alpine `combobox` component has named methods only
  (`open`, `close`, `move`, `choose`, `add`, `pick`, `removeChip`, `backspace`, `onKeydown`), clones a chip
  from the inert `<template x-ref="chip">`, and keeps focus in the input by cancelling `mousedown`
  on the list. The list comes from `searchUrl` as `<li role="option" data-value>` rows
  (`meal/_ingredient_options`). Do not use `<datalist>` (poor on phones). `sw.js` caches `app.js`:
  bump its `CACHE` name when the script changes.
- **Suggesting text field (`ui/_suggest_field`, #174):** the Tags field of the meal form. A plain
  text input (`name="tags"`, one comma-separated string, no chips) with the same ARIA combobox
  wiring and tokens as the combobox, but it only suggests. Parameters: `id`, `name`, `label`,
  `hint`, `value`, `error`, `searchUrl`, `listLabel`. The Alpine `tagSuggest` component works on
  the comma-separated segment under the caret: an `htmx:configRequest` listener swaps the
  request's parameters for `q` = that segment, and picking a row replaces the segment with the
  tag's exact spelling plus ", ". The rows come from `GET /meals/tags` (`meal/_tag_options`, no
  Add row; an empty body hides the list). Do not turn it into chips.
- **Content and status components (`ui/`, R2b):** `ui/_badge.jte` (`tone`: neutral, brand, accent,
  success, warning, danger, info; a span, never a control), `ui/_chip.jte` (a filter button with
  `aria-pressed`; selected is a fill plus a check), `ui/_slot_chip.jte` and `ui/_slot_dot.jte`
  (`slot` = `BREAKFAST`, `LUNCH`, `DINNER` or `SNACK`; the word comes from `ctx.t("slot.*")` and
  is passed in as `label`, and a chip always shows its icon). `ui/_card.jte` (`variant` default,
  accent or selected), `ui/_row.jte` (an `li` for a list in a `ul`), `ui/_avatar.jte` (initials
  passed in, decorative; `tone` gold, the default, or `soft` where gold is already spent, as in
  the phone top bar), `ui/_alert.jte` (`kind` success, info, warning or danger; warning and
  danger are `role="alert"`), `ui/_empty.jte` and `ui/_skeleton_rows.jte` (`aria-busy`, a
  screen-reader label). Every fragment takes its texts from the caller (`ctx.t` at the call site),
  so the templates need no `ViewContext`. Use the design tokens only: `ContentComponentsPageTest`
  fails on a raw palette class (`brand-700`, `stone-100`) in these fragments and in
  `dev/_content.jte`, and it reads each state from `/dev/ui`, so add a state to the test when you
  add one there.
- **Sheet and confirm dialog (R3, #75):** `ui/_sheet.jte` is a native `<dialog>` (a bottom sheet
  on phones, a centred dialog from `md`), `ui/_confirm.jte` is the destructive confirmation (always
  a centred `alertdialog`). Both take a `trigger` whose control has `x-on:click="show"` and close
  through `hide`; the Alpine `sheet` component in `app.js` traps Tab, restores focus to the
  opener and handles the phone's swipe-down. Chrome fires a dialog's `close` event a frame late,
  so the component gives the opener focus only when focus was lost (on the body); focus that moved
  on in the meantime stays where it went (a quick Enter on the next control, the conflict banner's
  action). Use `_confirm` for anything destructive, never a
  sheet for it. Never open a sheet from a sheet, and keep an open confirm out of any htmx swap
  region. `dev/_overlays.jte` shows both; `SheetAndConfirmE2ETest` drives them from the keyboard.
- **App shell and navigation (R4, #79):** `base.jte` draws `layout/_shell.jte` when `ctx.user()`
  is set (signed-in pages) and the plain anonymous header otherwise. The shell is `_topbar` +
  `_tabbar` on a phone and `_sidebar` on a desktop, both listing `NavDestination.visible(ctx.assistant())` (a
  destination with no page yet is left out, not dead: flip its `available` flag when its phase
  lands). The current tab comes from `ctx.active()`. The household switcher
  (`layout/_household_switcher.jte`, one per shell) is a `ui/_sheet` of the person's own households;
  each other one posts to `/households/{id}/switch`. Sign-out is a POST form (`layout/_sign_out`)
  with the CSRF token as the hidden field `_csrf`. Links between destinations are plain links, not
  `hx-boost` (see Current State). Labels that collapse with the sidebar use
  `[.is-collapsed_&]:sr-only`; the sidebar state and the tab bar's keyboard hiding are the Alpine
  `shell` component, and the arrow keys of `ui/_segmented` are the Alpine `segmented` component.
  Rules for new pages: no own header or navigation, use the shell's `ctx`; an icon-only button
  needs an `aria-label` or sr-only text (`UiGuardTest.iconOnlyButtonsHaveAnAccessibleName`).
- **Theme preference (R6, #87):** the theme is the cookie `mm_theme` (`light` | `dark` | `system`,
  UI-D8), written only by the browser (the Alpine `theme` component in `app.js`: `Path=/`, a year,
  `SameSite=Lax`, not `HttpOnly`) and only read by the server (`ViewContextAdvice` into
  `ViewContext.theme()`, `shared.web.Theme`, unknown means `system`), so `base.jte` can write
  `<html data-theme>` on first paint with no flash. No server write, so no CSRF question. The
  control is `layout/_theme_switch.jte` (buttons with `data-theme-choice` and `aria-pressed`,
  styled with the `aria-pressed:` variant); it is in the phone avatar menu and the desktop
  sidebar, so the component updates `aria-pressed` on all copies. A new page needs nothing: it uses
  the tokens, which already switch with `data-theme`. The `theme-color` metas get their `media`
  from `Theme.themeColorMedia`. `ThemePreferenceE2ETest` checks the first paint with JS off.
- **Sign-in, error and allowlist pages (R5a, R5c, #85):** built only from the `ui/`
  components and tokens, no `brand-\d`/`stone-` class (`UiGuardTest` checks every template). `login/page` and the standalone `error/_message` are one centred `ui/_card`
  outside the shell; the htmx error fragment is a `danger` `ui/_alert`. The allowlist remove is a `ui/_confirm` (not `hx-confirm`) whose confirm
  button sends `hx-include="#<id>-email"`, a hidden input beside it, because an address may
  contain a quote and must not be pasted into JSON. The id and the badge tone come from
  `AllowlistRow.domId()` and `badgeTone()`: JTE's `loop` variable does not exist here, and
  `UiGuardTest` reads an inline `!{var ...}` in a template as visible text. The whole `#allowlist` section is the swap target, so a
  successful remove also closes the dialog.
- **Household pages (R5b, #86):** every `household/*` template is built from the `ui/` components
  and tokens, with no `brand-\d`/`stone-` class left. A form fragment (`_create`, `_rename`) keeps
  its `<form>` as the root (htmx swaps it, and tests read `<form id="create-form"`) with
  `class="contents"` and a `ui/_card` inside; do not `scrollIntoView` such a form in a browser test,
  it has no box (use its input). A destructive button (remove a member, revoke an invite, leave,
  hand over) is a `ui/_confirm` with its `hx-post` in `attrs`, never `hx-confirm`; the response swaps
  the section the dialog sits in, which closes it. Give each dialog a unique id
  (`"remove-" + row.userId()`). The 409 of a rename is a `warning` alert with a Reload button, the
  other 4xx are a field error or a `danger` alert. Avatars in a list inside the shell use the `soft`
  tone, because the phone tab bar's current tab is the screen's gold highlight. An empty list in a
  card is a dashed `border-border-strong` box; a whole empty page is `ui/_empty`.
- **Plan templates (#111), `plan/template*.jte`:** the rename card copies `household/_rename`: a
  `class="contents"` form as the root, a `ui/_card` inside, a 422 under the field and a 409 as a
  `warning` alert with a Reload link. The delete confirm (`ui/_confirm`) posts to a URL with the
  version in the query string, so the dialog needs no hidden input. A 409 from the delete goes into
  `#plan-conflict` (`HX-Retarget`), which `app.js` already uses to close open dialogs.
- **Meal pages (#88), `meal/`:** built from the `ui/` components. The quick add is a
  name-only form in two copies, one in the phone's `ui/_sheet` and one inline from `md` up, with ids
  that differ by variant. A hidden `form` field says which copy posted, and `QuickAdd.variantOf`
  maps anything unknown to the inline copy, so a hand-edited value cannot reach an element id. A
  form that swaps itself (`hx-target="this"`, `hx-swap="outerHTML"`, as `meal/_form` and
  `meal/_quick` do) must answer with the same root element and attributes, because the response
  replaces it. The textarea and the occasion checkboxes in `meal/_form` have no `ui/` component yet;
  they use the same tokens as `ui/_field` and should move to `ui/` when a second page needs them.
- **Occasion pages (#112), `occasion/`:** the form copies `meal/_form`, including the textarea,
  and swaps itself with the same root `occasion-form`. The date and the kind are parsed leniently
  (`OccasionForm.parseDate` / `parseType`) and a bad value is refused by the service as a field
  error (422), never as an exception. A 409 on delete goes to `#occasion-conflict`, and `app.js`
  closes dialogs after a swap into it. Planning pages reuse the catalog's `meal.occasion.*` labels
  through `OccasionTypes.key`, so the words are translated once. The menu (#113) is edited through
  one page-level sheet, `occasion-pick-sheet`, at the end of `occasion/detail.jte` and outside
  every section, opened by the `sheetOpener` link `#occasion-add-meal`; its content
  (`occasion/_pick`) is a copy of the plan's pick sheet and reuses the `plan.pick.*` keys. A menu
  action redirects to `/occasions/{id}` **without** a `#menu` fragment (a URL that differs only in
  its fragment does not reload) and adds `HX-Refresh` when `PlanResponses.isSamePage` says htmx is
  already on that page. The self-swapping forms answer with the same root id:
  `occasion-pick-quick-form`, `occasion-save-template-form` and `occasion-use-form`. Read the
  occasion or template before parsing `mealId` or `date`, so a stranger gets 404 first.
- **Week view (#97), `plan/`:** one swap region, `#plan-week`, holds the stepper, the phone's
  strip and day list and the desktop table; `plan/_week` is the fragment and `plan/week` the page.
  The stepper links go through `HtmlAttributes.htmxFetch` and keep stable ids (`plan-prev`,
  `plan-next`, `plan-today`) so htmx returns focus to the same arrow after a swap. Back is safe
  because `htmx-config` has `refreshOnHistoryMiss: true` (history snapshots are off, so a miss
  reloads the page). Dates are formatted in the page model (`PlanDates`), never in a template, and
  the `slot-*` colour class is written as an `@if` chain so Tailwind finds it. `data-group` and
  `data-slot-id` are for tests.
- **Lunch first (#127, D30):** the week shows Lunch by default. The phone day card draws
  `DayPlan.shownGroups()` (Lunch and any slot with a meal) and keeps `hiddenGroups()` in a native
  `<details data-more>` ("Other meals"); the table draws every row but gives a row of a type with no
  meal in the week (`WeekPage.shownTypes()`) `hidden group-has-[:checked]/grid:table-row`, and the
  checkbox `#plan-show-all` ("Show all meals") inside the `group/grid` wrapper shows them. CSS only;
  write the variant classes whole and keep a space before `@endif`, or Tailwind misses the class.
  A test or script must open the disclosure or tick the box before it uses a hidden slot's control.
- **Recipe icon beside a meal's link (#200, D34), `meal/_recipe_link.jte`:** a planned meal and an
  occasion menu line hold a link to the meal's own page or slot, and the book icon that opens the
  recipe is a **sibling** of that link, never inside it (nested links are invalid HTML). The
  row is `flex` with the meal link `flex-1 min-w-0` and the icon `h-11 w-11`, so a long name still
  wraps. A library card shows only a `Recipe` badge, because the card's stretched link covers it.
  The "No recipe" chip is `recipe=none` in the URL and a hidden input in `#meal-state`; it is a
  filter on the found meals (`MealsPageFactory`), not a search field. `PlannedMeal` and `MenuLine`
  carry the files as their last component, so a test that builds one passes `List.of()`.
- **Recipe files on the meal form and page (#203):** the form's recipe picker is the strict combobox
  (above) with `searchUrl = "/recipes/options"`, field `recipes`, only while `ctx.recipes()`. The
  meal page's card `meal/_recipes.jte` is `<section id="recipes">` (the anchor #200's icon links to,
  `scroll-mt-20`) and is what htmx swaps (`hx-target="#recipes" hx-swap="outerHTML"`), so the "Add
  recipe" sheet (`meal/_recipe_sheet.jte`) and the remove confirms live inside it and close with the
  swap, like the invites. A hidden loader asks `GET /recipes/check?meal=<id>` on `load`; its answer
  is out-of-band swaps into the empty `recipe-state-<file id>` and `recipes-note` placeholders, so a
  slow Drive never delays the page, and a file that could not be checked is never flagged. The
  type icon comes from `RecipeIcons` (a Java block in a template would trip `UiGuardTest`).
- **Week editing (#98):** the week's many slot controls share two page-level sheets: a `ui/_sheet`
  with an empty `trigger`, opened by a link with `x-data="sheetOpener"`, `data-sheet="<id>"` and
  `hx-get`/`hx-target` (the link also works without JavaScript). A confirm may open from a sheet,
  because it is a centred alertdialog in the top layer and the `sheet` trap ignores a handled Tab; a
  sheet never opens from a sheet. A 409 is sent with `HX-Retarget: #plan-conflict`, and `app.js`
  closes every open dialog after a swap into `#plan-conflict` or `#error-slot`. A success redirect
  to the address the browser is already on (only the `#day` differs) would not reload, so the
  controller adds `HX-Refresh` when `HX-Current-URL` is that page. Read the scoped resource before
  parsing the other parameters, so a foreign id is 404 before any 400. A freshly swapped form takes a
  few milliseconds to get its htmx listeners: browser tests wait for `.htmx-added` to go before typing.
- **Week reuse (#110):** one more page-level sheet, `reuse-sheet`, opened like the other two. A
  confirm that posts a form's fields uses `hx-include="#<form-id>"` and sits outside that form (a
  dialog inside a swapped region disappears with the swap). A refused bulk action (same target,
  nothing to copy) answers 422 with `HX-Retarget: #plan-conflict`, so its dialogs close, exactly
  like the 409. `PlanResponses` owns the redirect and the conflict helpers for every `/plan`
  controller.
- **Rating (#128), `feedback/`:** the form `rating-form` swaps itself (`hx-target="this"`,
  `hx-swap="outerHTML"`) and answers 422 with the same root, so it keeps what was typed. Thumb down
  is the `UP` icon with `rotate-180`, never a new icon. A save sends `HX-Trigger: ratingSaved`
  instead of a redirect, and the prompt container `#rating-prompt` on the plan page reloads on
  `ratingSaved from:body`. The prompt and the slot sheet's rating section load over htmx because
  `planning` cannot import `feedback`. An empty prompt is a truly empty body (not whitespace), so
  the container's `empty:hidden` applies. The snooze cookie `mm_rating_snooze` holds a date only.
- **Meal history, "How it went" (#132), `feedback/_meal_history.jte`:** `meal/detail.jte` holds an
  empty `#meal-history` section that loads `GET /feedback/meals/{id}` on `load` (the same reason as
  the prompt: `catalog` may not import `feedback`). The fragment swaps only `#meal-history-body`, so
  the heading stays in the meal page. It shows no e-mail address and no rating form.
- **Entry fragments, the wizard on the plan page (#160), `assistant/`:** a module that other pages
  must not depend on adds its UI to them with an empty loader and `hx-trigger="load"`, never with an
  import. `plan/_week.jte` holds `#plan-assistant-entry` (`hx-get="/assistant/entry?week=…"`,
  `hx-swap="outerHTML"`), `plan/week.jte` holds `#assistant-notice` and `plan/_pick.jte` holds
  `#pick-assistant`. While `mm.ai.enabled` is false `AssistantGate` (one `HandlerInterceptor`, not a
  check per handler) answers those GETs with **204 and no body**, so the loader swaps in nothing and
  the page shows no button, no hint and not even a closed dialog; every other `/assistant/**` route is
  404. The entry fragment brings its own page-level `ui/_sheet` (`assistant-sheet`, `side = true`: a
  right-hand panel from `md` up) beside the button; `sheetOpener` only needs the dialog's id to exist.
  Rules for such fragments: a `secondary` button with the `wand` icon (never gold); the waiting state
  is CSS on htmx's `htmx-request` class (`[.htmx-request_&]:hidden`), so it needs no script; a form that
  can take seconds carries `data-abort-on-close`, and the `sheet` component aborts the request when the
  sheet closes (that is Cancel); an error alert sits inside the form it belongs to, so the typed text
  stays and "Try again" is the same submit button; a draft that was accepted meanwhile is a 409 into
  `#plan-conflict`, like any stale edit. The quick-request chips (`ui/_check_chip`) send `hint` values
  and the **controller** turns the four known ones into text; write each chip's translation key out in
  full (`assistant/_hint_chips.jte`), because `UiGuardTest` cannot see a key built as `"assistant.hint."
  + key`. Whatever the model wrote (summary, names, reasons, ingredients) is untrusted: it is only
  ever output with `${}`.
- **A navigation destination that can be off (#161).** `NavDestination.visible(boolean assistantOn)`
  lists the Wizard (`ASSISTANT`, `/assistant`) only while the assistant is on. The flag reaches the
  shell through `ViewContext.assistant()`, which `ViewContextAdvice` fills from an `AssistantSwitchSource`
  bean (`shared.web`, published by `assistant.internal.AssistantSwitchBean`, the same pattern as
  `ShellUserSource`). Templates call `NavDestination.visible(ctx.assistant())`. Do not give
  `NavDestination` a static setting or read configuration in it: a new switchable destination adds one
  flag, one `visible` filter and one bean, and nothing else. An absent bean (a slice without the
  assistant) means off.

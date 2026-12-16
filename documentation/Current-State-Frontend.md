# Current State: Frontend

What exists in `main` today: the signed-in app shell with the meal library, the week planner (with
reuse, plan templates and occasions), the ratings, the print page and the share links, built from
the design system (tokens, `ui/` components, light and dark themes), plus the sign-in, error and
household pages and the PWA shell with its install hint, and, when the assistant is switched on, the
Wizard (draft, one-slot, chat and occasion menu screens, see [[AI Assistant]]). Phases 0 to 5 and the
assistant (Phase 7) are built; what is still open is the owner's phone checks (#134 and the Wizard's). Planned UI work: [[Roadmap: Frontend]].

## Pages and templates

- `src/main/jte/layout/base.jte` is the frame of every page. A signed-in person gets the app shell
  (`layout/_shell.jte`, see "App shell and navigation" below). An anonymous visitor (sign-in, error
  pages) gets a plain header with the HU/EN language buttons (small POST forms), `<main>` with an empty `#error-slot`, and
  a footer. Touch targets are at least 44 px.
- `/` has no template: `household.internal.HomeController` redirects a signed-in person to `/plan`
  (or to `/households` when they have no household yet).
- `error/page.jte` + `error/_message.jte`: our 404, 403 and 500 pages (`AppErrorController`;
  other statuses show the 500 text). A normal request gets a full page. An htmx request gets the
  fragment, and `HX-Retarget` puts it into `#error-slot` so the page around it stays intact.
  Restyled in R5a (#85): the full page is a centred card (alert icon, `h1`, the sentence, a primary
  "Back to the home page" link); the fragment is a `danger` `ui/_alert` with a secondary link as
  its action. Both links are anchors styled like `ui/_button`, because that component renders a
  `<button>`.
  Exception: htmx 401/403 responses make `app.js` send the whole page to `/`, because an expired
  session looks like a 403; the server also answers an anonymous htmx request with 401 +
  `HX-Redirect: /login` (#12), which htmx follows by itself.
- Every template declares `@param ViewContext ctx`. `ViewContextAdvice` puts it into every
  controller's model, so templates write `ctx.t("key")` for text and nothing has to be passed by
  hand. `ViewContext` also carries `household`, the header's household (#41): its `name()` is `null` for a
  signed-in person with no household, whose shell then says "Create a household"; the whole
  field is `null` on public pages. `ViewContext` also carries `user` (the shell's name and
  initials, `null` when anonymous, which is what picks the layout) and `active` (the navigation
  destination the page belongs to, see below).
- `household/page.jte` + `_content.jte`, `_create.jte`, `_rename.jte`: the `/households` page
  (#41, restyled in R5b, #86). One h1, then cards built from the `ui/` components: a card of rows
  (one per household, with an Owner or Member badge; the current one is a selected row with a
  Current badge and a check, and carries the Members link), a rename card (owners of the current
  household only) and a create card. A person with no household sees `ui/_empty` instead of the
  list, and the Create button is the page's primary one only then (otherwise secondary). Switching
  to another household is not on this page: it is the household switcher in the shell (R4). The
  forms are htmx posts and the `<form>` is the root of its fragment (`display: contents`, so the
  card inside lays out like the others). A rejected form answers 422 with just that form, the
  message under the field (`ui/_field`) and the typed text kept; a 409 (someone else renamed the
  household first) shows a warning alert with a Reload button instead, and keeps the typed name. A
  success sends the browser on with `Htmx.redirect` (`HX-Redirect`, because a plain 302 would be
  followed inside htmx's fetch and swap a whole page into the form).
- `household/_invites.jte` (#42, R5b): the owner-only "Invite someone" card of that page, an e-mail
  field, a lifetime select (`ui/_select`), and the list of invites as rows with a status badge
  (Waiting, Used, Revoked, Expired), the expiry and, while pending, a Revoke button that opens a
  `ui/_confirm` naming the address. With no invites the list is a dashed "No invites yet" box. Posts
  swap the whole `#invites` section (`hx-target="#invites"`), which also closes the open dialog; the
  new link appears in a success alert, in a read-only field, in that response only.
  `household/join.jte` is the page an invite link opens: a centred card with the household name and
  a Join button, or a danger alert with the reason the link was refused (the status code is 404,
  403 or 410) and a way back.
- `recipes/_folder.jte` (#202): the owner-only "Recipe folder" card under the invites card. The
  households page does not draw it: it holds one `div` that loads `GET /recipes/folder` on `load`
  (`household` may not import `recipes`, and reading Drive takes a few seconds), and only when
  `ctx.recipes()` is on and the person owns the current household. Not connected: three numbered
  steps (share with the app's address as Viewer, copy the link, paste it), the address in a
  read-only field with a Copy button (the `clipboard` component), and a link field with
  `novalidate`, so the server judges a long Drive link. A refused link is 422 with the card, the
  reason under the field (one message per `FolderProblem`; "not shared" says a new share can take
  a few minutes) and the typed link kept. Connected: the folder's name, the file count, the
  last-read time, a warning when the list is cut at its limit or Drive could not be reached, a
  Refresh button and a Disconnect button behind a `ui/_confirm`. Every action answers with the
  whole `#recipe-folder` section. A plain member gets 204 on the GET (no card) and 403 on each POST;
  refresh is owner-only here, although the service lets any member refresh. The card shows the
  app account's address to the owner only, and says that the account can read every file and
  that all members see the file names.
- `household/members.jte` and `household/_members.jte` (#43, R5b): the page at
  `/households/members` (linked from the current household's row on `/households`). Everyone sees
  the members as rows with an avatar (the initials come from `MemberRow.initials()`, which reuses
  the shell's rule), name, e-mail and an Owner or Member badge, and a "Leave the household" button.
  Owners also get "Make owner" and "Remove" on every other row. Each of these opens a `ui/_confirm`
  that names the person (the old `hx-confirm` browser dialogs are gone); its confirm button posts and
  swaps the whole `#members` section, which closes the dialog. A refused action (the last owner
  leaving, an owner naming themselves) answers 409 with the same section and a danger alert; a
  successful leave sends the browser to `/households` with `HX-Redirect`. The avatars use the
  `soft` tone: on a phone the tab bar already spends the screen's one gold highlight on the current
  tab.
- `admin/allowlist.jte` and `admin/_allowlist.jte` (#45, restyled in R5c, #85): the page at
  `/admin/allowlist`, admins only, inside the shell in a reading-width column. Two cards: "Let
  someone in" (a `ui/_field` with the 422 message under it and a primary Add button) and the list
  (a `ui/_row` per address: the address, a badge for where it came from and when it was added). Every
  row except the bootstrap admins has a danger Remove button that opens a `ui/_confirm` dialog
  ("Remove x@y?"); the dialog's confirm button posts with `hx-include` pointing at a hidden input
  holding the address (so no JSON is built in an attribute). Posts swap the whole `#allowlist`
  section, which also closes the open dialog; a refused change answers 422 (add) or 409 (remove) with
  the same section and the message.

## Meal pages (#88)

The meal library: a searchable list with filters, one meal's page, the create and edit form, the
phone's quick add, and archive and restore. The controllers are `MealLibraryController` and
`MealFormController` in `catalog/internal`, the page models are `MealsPage`, `MealFilter`,
`MealForm` and `MealFormPage`, and the templates are in `meal/`. Every route is registered in
`TenantEndpoints`, so the tenant guard test checks it: a person in no household gets 404, and so
does a meal of another household. Every member may use the library, so no route is owner-only. The
behaviour is in [[Current State: Backend]].

- **Routes:** `GET /meals` is the list, with `q` (part of a name), `tag`, `archived=true` and
  `sort` (`recent`, the default, or `name`), and `recipe=none` (only meals without a recipe file;
  the "No recipe" chip). `GET /meals/{id}` is one meal. `GET /meals/new` and
  `POST /meals` create a meal; `GET /meals/{id}/edit` and `POST /meals/{id}` edit it.
  `POST /meals/quick` is the quick add (name only). `POST /meals/{id}/archive` and
  `POST /meals/{id}/restore` take a meal out of the list and put it back.
- **The list's state is in the URL.** `MealFilter` reads the parameters, and every chip, segment
  and the search box keeps the parts it does not change, so a reload, Back and a shared link show
  the same list. A tag filter is one tag at a time; pressing the chip of the active tag clears it.
  "Show archived" adds the archived meals.
- **Recently used first** is the default sort: the meals planned lately come first, the most
  recently planned first, then the others, newest first. "A to Z" sorts by name. The planned order
  comes from the plan, through the catalog's `RecentMealsProvider`.
- **htmx on the list:** the search box waits 300 ms after the last keystroke, then fetches only the
  results (`meal/_results.jte`) into `#meal-results` and updates the address. The tag chips, the
  archived chip and the sort segments do the same. The search box is a GET form, so Enter works
  without htmx. The list URL answers an htmx request with the results only and any other request
  with the whole page (`Htmx.view`).
- **Phone and desktop quick add:** on a phone a floating add button (`ui/_fab`) opens the quick-add
  form in a bottom sheet (`ui/_sheet`). From `md` up the same form is a bar under the heading. There
  are two copies with their own ids (`quick-sheet-form` and `quick-bar-form`); a hidden field
  `form` says which copy posted, so a rejected name draws the same copy again.
- **Saving and refusing:** a saved create, edit, quick add, archive or restore ends with
  `Htmx.redirect`: to the list, or to the meal's page after an edit or a restore. A rejected form
  answers 422 with its own fragment, the message under the field and what was typed, so nothing is
  lost. A form that was opened before someone else saved the meal answers 409 with a warning and a
  link to reload the edit form, and nothing is written. A rejected quick add answers 422 with the
  quick-add form for htmx; without htmx it shows the full create form with the name filled in.
- **Archive** is behind the confirm dialog (`ui/_confirm`, a centred alert), because it takes the
  meal out of the list. The meal keeps its history and its planned slots, and its page then shows an
  info alert with a Restore button.
- **Recipe files open in a new tab** with `rel="noopener noreferrer"`, so the other site cannot reach
  back into this tab. The list card has no such link, because a link inside the card's stretched link is
  not allowed; it shows a neutral "Recipe" badge with the book icon instead (#200). The old web-link
  field is gone (#205); a post that still sends `recipeUrl` is saved without it.
- **Recipe icon (#200):** a planned meal (week, `plan/_meal_item.jte`) and an occasion menu line
  (`occasion/_menu.jte`) show a 44 px book icon beside the meal's own link (`meal/_recipe_link.jte`),
  never inside it. One file opens `RecipeFile.href()` in a new tab (`rel="noopener noreferrer"`);
  several open `/meals/{id}#recipes`; none draws nothing. The accessible name carries the meal's
  name (`meal.recipes.open` / `meal.recipes.openSeveral`). The printed week and the public share
  page draw no icon and no link (D28). `PlannedMeal` and `MenuLine` carry the files as their last
  component.
- **Recipes page (#204):** while the recipes feature is on (`ctx.recipes()`, `mm.recipes.enabled`),
  a **Meals | Recipes switch** (`recipes/_switch.jte`) sits under the heading of the Meals page and
  of `GET /recipes`. It looks like `ui/_segmented`, but the two segments change pages, so they are
  plain links in a `nav` with `aria-current="page"`, not a tablist. The recipes page is not a
  navigation destination (a sixth tab does not fit on a phone): `NavDestination.matching` maps
  `/recipes` to Meals, so the Meals tab stays lit. With the feature off there is no switch and
  `/recipes` is a 404. See "Recipes page" below.
- **Recipe files on the form and the meal page (#203):** while the recipes feature is on
  (`ctx.recipes()`), the form has a recipe picker right under the name (`ui/_combobox` with
  `allowNew = false` and `include = "#meal-name"`, field `recipes`). Opening it suggests the files
  that look like the meal's name; chips show the file's name and carry its Drive id; text that matches
  no file cannot be added, with Enter or otherwise (Enter never saves the form while text is typed).
  The controller resolves the posted ids with `RecipeResolver` before the save: a file the meal already
  links is not asked from Drive, so saving works while Drive is down; an id outside the household's
  folder is a 422 (`meal.error.recipes.*`) and the re-render keeps the known chips with their names
  and draws the others as "Unknown file"; a form opened before the meal page changed its files is a
  409 with the chips kept. With the feature off the form has no such field and saving leaves the
  meal's files alone. `GET /meals/new?recipe=<id>` opens the form with that file linked and the
  name filled in from the file (`RecipeFile.suggestedMealName()`); an unknown id, or a Drive that
  does not answer, opens the empty form.
  The meal page has a "Recipes" card (`meal/_recipes.jte`, `id="recipes"`, the target of the book
  icon's `/meals/{id}#recipes`, `scroll-mt-20` below the phone's top bar): each file has a type icon
  (`RecipeIcons`), its name as a link that opens `RecipeFile.href()` in a new tab, a place for a
  badge and a remove button behind a `ui/_confirm`. "Add recipe" (`meal/_recipe_sheet.jte`) opens a
  sheet whose search is the same combobox in submit mode: choosing a row posts the file id to
  `POST /meals/{id}/recipes` at once; `POST /meals/{id}/recipes/{fileId}/remove` unlinks one (a file
  someone else already removed is a quiet 200). Both answer with the card, which replaces the
  section (and so closes the sheet and the confirms): 422 for a file outside the folder, Drive down or
  more than 10 files, 409 when another change raced. After the page has loaded, a hidden loader asks
  `GET /recipes/check?meal=<id>` (`RecipeCheckController`, `recipes/_check.jte`): it answers with
  out-of-band swaps only, a "Not in the folder" badge on each file that is really gone and, when some
  file could not be checked (Drive down, no folder, an untrustworthy list), one quiet note; such a
  file is never flagged. With the feature off the card is a read-only list (and absent for a meal
  with no files): no add or remove button, no check, and both routes are a 404. Tests:
  `MealRecipesPagesTest`, `MealRecipesOffTest`, `MealPageModelsTest` and the browser test
  `RecipePickerE2ETest` (form, sheet, remove, missing file, new meal from a file).
- **Ingredients (#156):** the form has an ingredient picker (`ui/_combobox`, below) under the tags.
  `GET /meals/ingredients?q=` (`IngredientOptionsController`, a member-only route registered in
  `TenantEndpoints`) answers with the rows of the list only (`meal/_ingredient_options.jte`): the
  household's own ingredients first, then the built-in list, at most 20, matching ignoring case and
  accents ("tojas" finds "tojás"), and an "Add «text»" row when nothing listed is exactly that text.
  The chips post as the repeated field `ingredients`, one hidden input each, never as one joined
  text (a name may hold a comma; `MealFormController` reads `getParameterValues`, because Spring
  would split a single value at commas). A 422 draws the chips again from `MealForm.ingredients`.
  The card and the meal's page show the ingredients as neutral badges (the tags stay violet). The
  list has a second chip row, "Filter by ingredient", shown when some meal has an ingredient; it
  uses the `ingredient` URL parameter and, like the tag row, one at a time. The row lists the
  ingredients of the whole library, so it does not shrink while one is chosen.
- **Tag suggestions (#174):** the Tags field is still one text input named `tags` with
  comma-separated values (the post, the 422 re-render and the controllers are unchanged), now drawn
  by `ui/_suggest_field` (below). `GET /meals/tags?q=` (`TagOptionsController`, member-only,
  registered in `TenantEndpoints`) answers with the rows only (`meal/_tag_options.jte`): the
  household's tags that are on a meal and contain the text, ignoring case and accents, most used
  first, at most 10. There is no "Add" row and no "none" row (the field is free text), and an empty
  answer hides the list. The new keys are `meal.form.tags.suggestions` and the changed
  `meal.form.tags.hint`.
- **Occasion types** are checkboxes on the form and badges on the meal's page. The labels come from
  the `meal.occasion.*` keys.
- **Templates:** `meal/list.jte` (the page) and `meal/_results.jte` (the part htmx swaps),
  `_card.jte` (one meal in the list), `detail.jte`, `form.jte` (the create and edit page) and
  `_form.jte` (its form, which swaps itself), `_quick.jte` (the quick-add form) and
  `_ingredient_options.jte` (the picker's list rows), `_link_button.jte` (a link drawn like a `ui/_button`, because `ui/_button` always draws a
  `<button>`). The textarea and the occasion checkboxes are drawn in `_form.jte` itself, since the
  design system has no component for them yet.
- **Tests:** `MealPagesTest` runs the pages through MockMvc (the list, filters, sort, htmx
  fragments, the form, the tenant cases), `MealPageModelsTest` covers the page models, and the
  browser test `MealPagesE2ETest` adds, finds, edits, archives and restores a meal at phone and
  desktop size.

## Recipes page (#204)

`GET /recipes` lists the files of the household's connected Google Drive folder (#199) with the
meals that use them. `RecipesController`, `RecipesPageFactory`, `RecipesPage`, `RecipeRow` and
`RecipeFilter` are in `recipes/internal`; the templates are `recipes/page.jte`, `_list.jte`, `_row.jte`
and `_switch.jte`. The route is registered in `TenantEndpoints` (every member, no owner-only part).
Every member sees the names of all files in the folder; the meals are the current household's only.

- **The list.** Each file is a card: the icon of its kind (`RecipeKind`: text and PDF, table, picture,
  book for anything else), its name (a link that opens the file in Drive in a new tab,
  `rel="noopener noreferrer"`; the address is built by `RecipeFile.href()`), the subfolder it sits in,
  and the meals that use it (links to their pages; an archived meal is marked "archived"), or a
  gold "Not linked to any meal yet" badge. **Make a meal** links to `/meals/new?recipe=<id>` (the
  form of #203 fills in the name and links the file). With no search text the files are in
  Hungarian name order; with text they are ranked as in the recipe picker (names first, then files
  Google found by their text, marked "found in the file's text"), at most 100.
- **Not linked yet** is a chip (`ui/_chip`) that keeps only the files no meal uses. A file used only
  by an archived meal counts as linked. The state is in the URL (`/recipes?q=leves&unlinked=true`,
  `RecipeFilter`), so a reload, Back and a shared link show the same list. The search box and the
  chip swap only `#recipes-results` (`_list.jte`, the same markup as the page; `Htmx.view`).
- **The join** is done in memory, once per request, in `RecipesPageFactory`: the files come from
  `RecipeService` (`status`, `list` or `search`), the uses from `MealService.recipeUse`.
- **Empty states** (`ui/_empty`): no folder (the owner is told to connect one on the Household page,
  with a button there; a member is told to ask the owner), an empty folder, "every file has a
  meal" (the chip with nothing left) and "no match" (with a clear-filters button).
- **When Drive does not answer** the page never turns that into "nothing found": with an older list
  it shows that list under a warning; without one, a danger alert. A failed search inside the
  files keeps the name matches under a warning. A folder cut at its limit shows an info alert.
- **Sizes.** Cards are one column on a phone, two from `md` and three from `xl`. The name wraps
  rather than being cut, and the links and buttons are at least 44 px tall.

## Week view (Phase 3, #97)

The week planner page `GET /plan`, which shows the plan and (since #98, see "Editing the week"
below) lets every member change it. The controller is `PlanController` in
`planning/internal`, the page models are `IsoWeek`, `WeekPage`, `DayPlan`, `SlotRow`, `SlotGroup`
and `PlannedMeal`, `WeekPageFactory` builds them and `PlanDates` formats the dates, and the
templates are in `plan/`. The route is registered in `TenantEndpoints`: a person in no household
gets 404, and another household's slots never show. Every member may look. The behaviour behind it
is in [[Current State: Backend]].

- **Route and parameter:** `GET /plan?week=2026-W45`. The `week` value is an ISO week
  (`YYYY-Www`, Monday to Sunday, so `2026-W53` and `2026-W01` cross the year). It is read with a
  strict regex and checked against the weeks the year really has; a missing or invalid value means
  this week, by the application `Clock`. The URL answers an htmx request with the `plan/_week`
  fragment and any other request with the whole page (`Htmx.view`).
- **Phone and desktop:** below 1024 px the page shows a week strip (seven day buttons that jump to
  the day) and seven day sections. From 1024 px (`lg`) it shows a table, one column per day and one
  row per slot type. The table starts at `lg` and not at `md` because at 768 px eight columns are
  about 80 px each, too narrow for a meal name. Both versions are in the markup and CSS shows one.
- **Lunch first (#127, D30):** Lunch is the household's main meal, so it is the only slot always
  drawn. On the phone a day section shows Lunch plus any slot that already holds a meal
  (`DayPlan.shownGroups()`), and the remaining empty slots sit in a native `<details>` ("Other
  meals" / "Más étkezések", `plan.slot.more`) with their usual add controls
  (`DayPlan.hiddenGroups()`); a day with all four slots filled draws no disclosure. In the table
  the Lunch row is always shown and the row of another type is shown when any day of the week holds
  a meal of that type (`WeekPage.shownTypes()`); the other rows are in the markup with the classes
  `hidden group-has-[:checked]/grid:table-row` and appear when the viewer ticks **Show all meals**
  (`plan.grid.showall`, the checkbox `#plan-show-all` above the table). That is CSS only (the
  wrapper is `group/grid`), so there is no JavaScript. A swap or reload closes the disclosure and
  clears the box. Nothing changes in the backend: all four `SlotType`s exist and copying,
  templates, occasions and ratings work on all of them.
- **Today** is marked in both: the strip's day circle and the table's column header carry
  `aria-current="date"`, and the day section header and the column header have a gold fill with a
  "Today" badge.
- **The stepper** (`plan/_week_stepper.jte`): previous and next are links, so they work without
  JavaScript. With htmx each fetches its week into the one swap region `#plan-week` and pushes the
  URL (`HtmlAttributes.htmxFetch`). The arrows and "Back to this week" (shown only when today is
  outside the shown week) have stable ids (`plan-prev`, `plan-next`, `plan-today`), because htmx
  gives focus back to the element with the same id after a swap, so a keyboard user stays on the
  arrow. On a desktop ArrowLeft and ArrowRight click the arrows (the Alpine `weekKeys` component);
  keys in a field, with a modifier, in a tab list or while a dialog is open are left alone.
- **Back after a swap:** `htmx-config` has `refreshOnHistoryMiss: true`. History snapshots are off
  (`historyCacheSize: 0`), so without it a Back after an htmx swap that pushed the URL refetched
  the page with `HX-Request` and swapped only a fragment into `<body>`. Now a history miss reloads
  the whole page. This also fixes Back on `/meals`, which had the same fault.
- **Content:** a slot with meals shows each meal's name, a book icon when it has recipe files
  (#200), an "Archived" badge for an archived meal (the plan keeps it) and the slot's note; every slot that is drawn, empty or not, ends with an add control. The names come from one `MealService.search` of the whole library (archived included), not one
  lookup per slot.
- **Templates:** `week.jte` (the page) and `_week.jte` (the swap region), `_week_stepper.jte`,
  `_strip.jte`, `_day.jte` and `_slot_row.jte` (the phone), `_grid.jte` and `_cell.jte` (the
  desktop), and `_slot_items.jte` and `_meal_item.jte` (shared). Dates are formatted in the page
  model and never in a template; the `slot-*` colour class is an `@if` chain so Tailwind finds it.
  `data-group` and `data-slot-id` are for the tests.
- **Tests:** `IsoWeekTest` (year boundaries, invalid codes), `PlanPageModelsTest`, `PlanPagesTest`
  (MockMvc: the page, an htmx fragment, planned meals, the lunch-first disclosure and table rows,
  another household, a stranger, English) and the browser tests `PlanWeekE2ETest` and
  `PlanEditingE2ETest` at phone and desktop size.
- **Not yet:** swipe to change week (dropped from the design on 2026-11-02, see `plan-ui-redesign.md` §4).

### Editing the week (#98)

`PlanSlotController` (`planning/internal`) holds the edit routes. All are registered in
`TenantEndpoints` and open to every member.

| Route | What it does |
|---|---|
| `GET /plan/pick?date=&slot=&q=` | the pick sheet's content (also a page of its own) |
| `POST /plan/slots` | plans a library meal (`date`, `slot`, `mealId`) |
| `POST /plan/slots/quick` | creates a meal from a name and plans it, in one transaction |
| `GET /plan/slots/{id}` | the slot editor (also a page of its own) |
| `POST /plan/slots/{id}/note`, `/move`, `/reorder`, `/remove` | change one slot |

- **Two page-level sheets.** A week has up to 56 slot controls (28 on the phone list, 28 in the
  table), and `ui/_sheet` expects its trigger inside itself. So `plan/week.jte` holds one
  `pick-sheet` and one `slot-sheet` (with an empty trigger), outside `#plan-week` so a week swap never
  removes an open dialog. A control opens one through the Alpine `sheetOpener` component
  (`x-data="sheetOpener"`, `data-sheet="pick-sheet"`): it empties the sheet body and sends the event
  `mm:open-sheet`, which the `sheet` component listens for, and the same element's `hx-get` loads the
  content into `hx-target`. The control is a real link (`/plan/pick?...`, `/plan/slots/{id}`), so
  without JavaScript it opens the same content as a page (`plan/pick.jte`, `plan/slot.jte`).
- **The pick sheet** lists library meals, the recently planned first and then by name, at most 20
  (it says so when there are more; the search narrows). The search refetches the fragment and swaps
  only `#pick-results`, so the box keeps focus. Each meal is a one-button form. "Create and add"
  (`PlanningService.quickAddAndPlan`) makes a new meal from a name; a rejected name comes back as the
  same form with 422 and the typed text.
- **The editor** has the note form, the move form (a day of this week and a slot type), up and down
  buttons (only the directions that exist) and "Remove from the plan". Remove is a `ui/_confirm`
  opened from inside the slot sheet. That is allowed: the confirm is a centred `alertdialog` in the
  browser's top layer, and the `sheet` component's Tab trap ignores a Tab event the inner dialog
  already handled. Escape closes only the confirm, and focus goes back to the Remove button. Every
  form carries the slot's version.
- **Success** ends with `Htmx.redirect` to `/plan?week=...#day-...`. The browser only jumps to the
  `#day` part when it is already on that exact address, which would leave the old plan on screen, so
  when htmx reports (`HX-Current-URL`) that the person is on that page, the answer adds `HX-Refresh`
  and htmx reloads it.
- **A stale version** (another tab changed the slot first; a missing version counts as stale) is 409
  with nothing written. For htmx the answer is the warning alert "Someone else changed the plan"
  with a Reload link, sent with `HX-Retarget: #plan-conflict`; `app.js` closes every open dialog
  after a swap into `#plan-conflict` (or `#error-slot`) and focuses the alert's action. Without htmx
  the answer is the whole week page with the banner. A too-long note is 422 with the form again.
- **Status codes:** the slot is read first (household-scoped), so another household's slot is 404
  before anything else; then a malformed `date`, `slot` or `mealId` is 400 (`PlanParams`). The tenant
  guard sends no parameters, which is why the order matters.
- **Templates:** `plan/_pick.jte` and `_pick_quick.jte` (the pick sheet), `_slot_editor.jte` and
  `_note_form.jte` (the slot sheet), `_conflict.jte` (the 409 banner), `pick.jte` and `slot.jte` (the
  same content as pages).
- **Tests:** `PlanEditingPagesTest` (MockMvc, every route and status), `PlanEditingModelsTest`,
  `PlanParamsTest`, `PlanningServiceTest` (`slot`, `quickAddAndPlan`), the rows in
  `TenantIsolationTests`, and the browser test `PlanEditingE2ETest` at phone and desktop size
  (quick add with its 422, library pick, note, reorder, move, remove behind the confirm, the
  two-tab conflict, keyboard focus), which also saves screenshots in both themes.

### Reusing days and weeks (#110)

`PlanReuseController` (`planning/internal`) puts the backend of #109 (copy, plan templates,
occasions) on the week page. All routes are registered in `TenantEndpoints` and open to every member.

| Route | What it does |
|---|---|
| `GET /plan/reuse/day?date=` and `GET /plan/reuse/week?week=` | the reuse sheet's content (also a page of its own, `plan/reuse.jte`) |
| `POST /plan/days/copy?mode=` (`from`, `to` dates) | copies a day onto another |
| `POST /plan/weeks/copy?mode=` (`from`, `to` week codes) | copies a week onto another, each meal keeping its weekday |
| `POST /plan/templates` (`scope`, `date`, `name`) | saves a day or a week as a template |
| `POST /plan/templates/{id}/apply?mode=` (`date`) | applies a template to a day, or to the week of the date |

- **One page-level sheet**, `reuse-sheet`, a third beside the pick and slot sheets in `plan/week.jte`.
  It opens from a Reuse icon in each day (phone day header, desktop column header, both with
  `data-reuse="<date>"`) and from the "Reuse this week" button under the stepper
  (`#plan-reuse-week`). All are real links, so without JavaScript they open `plan/reuse.jte`.
- **Three parts** (`plan/_reuse.jte`): copy to another day (a date field, preselected to the same
  weekday a week later) or to another week (a select of the next 12 weeks, the shown week left out);
  save as a template (`_reuse_save.jte`); apply a template of the same scope. An empty day or week
  only offers the templates, since there is nothing to copy or save.
- **Add and Replace.** "Add" merges the copy after the meals already there. "Replace" empties the
  target first and sits behind a `ui/_confirm`. The copy form's confirm sits **after** the form
  (a dialog inside a swapped region would vanish) and its button sends the form's fields with
  `hx-include="#copy-form"`. A template's Replace confirm has no form around it, so its address
  carries the date (`...apply?mode=REPLACE&date=...`).
- **Results.** Success redirects to the target day's week (`PlanResponses.toDay`). Copying onto the
  same day or week, or from an empty one, is 422 with `HX-Retarget: #plan-conflict`, so every open
  dialog closes and a warning with a Reload link shows (`plan/_reuse_error.jte`; without htmx the
  whole week page carries it). A replace that lost a race is the existing 409 banner.
- **Saving a template.** The form swaps itself (`hx-target="this"`): a blank or too-long name comes
  back as the same form with 422, the message under the field and the typed text kept; success
  replaces it with a success alert and a link to the templates page. Without htmx success is a 303
  to `/plan/templates`.
- **The occasion strip** (`plan/_occasions.jte`): the week's occasions (`OccasionService.between`)
  are gold-soft links to `/occasions/{id}` above the days. A "Templates" link in the page header
  goes to `/plan/templates`.
- **`PlanResponses`** (`@Component`) owns the redirect (`toDay`, `isSamePage`) and the 409/422
  banner helpers that `PlanSlotController` used to hold privately, so every `/plan` controller
  answers the same way.
- **Status codes:** `apply` reads the template first (household-scoped), so another household's
  template is 404 before any 400; `mode`, `scope`, `date` and week codes are parsed strictly (400).
- **Tests:** `PlanReusePagesTest` (MockMvc, every route and status), `PlanReuseModelsTest`,
  `PlanParamsTest`, the six new rows in `TenantIsolationTests`, `PlanEditingPagesTest` (guards the
  `PlanResponses` refactor) and the browser test `PlanReuseE2ETest` at phone and desktop size.

## Plan templates (#111)

The template list and one template's page, under `/plan/templates`. The controller is
`PlanTemplateController` in `planning/internal`; its page models are `TemplatesPage`,
`TemplateRow`, `TemplatePage`, `TemplateDayLines` and `TemplateLine`, built by
`TemplatePageFactory`; the templates are `plan/templates.jte`, `plan/template.jte`,
`plan/_template_rename.jte` and `plan/_template_conflict.jte`. Templates are made on the plan
(#110); this page only lists, shows, renames and deletes them.

- `GET /plan/templates` shows the household's day templates and week templates in two cards, sorted
  by name, each row with the meal count. With no template at all it shows one empty state that links
  back to the plan.
- `GET /plan/templates/{id}` shows the meals per day in plan order with the slot chip, the note and
  an Archived badge. A week template names the weekdays: the label comes from a reference Monday,
  so only the weekday name is formatted. A hint says that the template is applied from the plan.
- `POST /plan/templates/{id}/rename` (`version`, `name`): a blank or too-long name is 422 with the
  message under the field and the typed name kept; a stale version is 409 with a warning above the
  field and a Reload link. A success sends the browser back to the page.
- `POST /plan/templates/{id}/delete?version=`: behind a `ui/_confirm`. A success goes to the list; a
  stale version is 409 and, for htmx, the banner goes into `#plan-conflict` and the dialog closes.
- Every member may rename and delete (PLAN.md D26). A template of another household is 404 on all
  four routes, and the four are registered in `TenantEndpoints`.
- Tests: `PlanTemplatePagesTest` drives the pages through MockMvc (Anna and Bela, the 404s, both
  answers with and without htmx); `PlanTemplateModelsTest` covers the page records and the message
  keys.

## Occasions (#112, #113)

An occasion is a dated event (a birthday, a holiday, a party or another day) with a name, notes and
a menu of library meals. The menu can be saved as an **occasion template** and planned again on
another date. Every member may do everything with them (PLAN.md D26), and the pages are scoped to
the household, so another household's occasion, menu item or template is a 404 on every route.

| Route | What it does |
|-------|--------------|
| `GET /occasions` | The list. The nearest occasion on or after today is the gold-soft card, with its Today badge when it is today. The later ones follow in date order, then the past ones, newest first. With no occasions, an empty state invites the first one. Below it, a **Templates** section lists the household's occasion templates (also under the empty state). |
| `GET /occasions/new`, `POST /occasions` | The create form. A saved form redirects to the new occasion. |
| `GET /occasions/{id}` | The detail page: the name, kind badge, date, notes, the editable menu, "Save as a template" and the actions Edit and Delete. |
| `GET /occasions/{id}/edit`, `POST /occasions/{id}` | The edit form and its save. |
| `POST /occasions/{id}/delete?version=N` | Delete, behind a confirm dialog. |
| `GET /occasions/{id}/pick?q=` | The pick sheet's content (also a page of its own, `occasion/pick.jte`). |
| `POST /occasions/{id}/menu` (`mealId`) | Adds a library meal to the end of the menu. |
| `POST /occasions/{id}/menu/quick` (`name`) | Creates a meal from a name and adds it. |
| `POST /occasions/{id}/menu/{itemId}/move` (`position`) | Moves a line to a place; the other lines are renumbered. |
| `POST /occasions/{id}/menu/{itemId}/remove` | Takes a line off the menu (the meal stays in the library). |
| `POST /occasions/{id}/template` (`name`) | Saves the menu, kind and notes as a template and goes to its page. |
| `GET /occasions/templates/{id}` | The template page: kind, notes, menu, "Plan it again" and Delete. |
| `POST /occasions/templates/{id}/use` (`date`) | Creates an occasion with the template's name, kind, notes and menu on that date and opens it. |
| `POST /occasions/templates/{id}/delete` | Deletes the template; occasions made from it stay. |

- **Form (`occasion/_form`):** name, date, kind (birthday, holiday, party, other) and notes. A
  rejected form returns the same fragment with **422**, the message under the one wrong field and
  what was typed. The date and the kind are read leniently (`OccasionForm.parseDate` /
  `parseType`): anything that is not a date or a kind becomes a field error from the service, never
  an error page. A stale edit returns **409** with the warning and a Reload link.
- **Delete:** a stale delete (the occasion changed since the page was drawn) is **409**. With htmx
  the banner goes into `#occasion-conflict` (`HX-Retarget`), and `app.js` closes the open dialog
  after that swap. Without htmx the detail page is drawn again with the banner.
- **Menu (#113):** `OccasionMenuController` holds the menu routes. Each meal is linked and has an
  Archived badge when archived, and a book icon after its name when it has recipe files (#200). "Add a meal" (`#occasion-add-meal`) opens the page-level
  `occasion-pick-sheet`, a `ui/_sheet` at the end of `detail.jte`, outside every section, through
  the Alpine `sheetOpener` (the link also works without JavaScript, as the page `occasion/pick`).
  The sheet is a copy of the plan's: library meals with recently planned ones first, a search that
  swaps only `#occasion-pick-results`, at most 20 meals, and "Create and add" by name. It reuses
  the `plan.pick.*` texts. A rejected name is **422** with the same `occasion-pick-quick-form` and
  the typed text. Each line has Move up and Move down (only where the move is possible; they have
  no icon, because the UP icon is a thumbs-up) and Remove behind a `ui/_confirm` (`remove-item-<id>`).
- **Success redirects without a fragment.** Every menu action ends with `Htmx.redirect` to
  `/occasions/{id}` and no `#menu`, because a URL that differs only in its fragment is a jump
  within the page and does not reload. When htmx says (`HX-Current-URL`) the person is already on
  that page, the answer adds `HX-Refresh`, through `PlanResponses.isSamePage`. The page reloads, so
  no swap ever removes an open confirm.
- **Save as a template:** under the menu, only when it has meals. `occasion-save-template-form`
  has a name field pre-filled with the occasion's name. A blank or long name, or an empty menu, is
  **422** with the message under the field and the typed name; a save goes to the new template's
  page.
- **Template page:** shows the kind, notes and menu (meal names link to the library), the
  "Plan it again" form (`occasion-use-form`: a date; none or a malformed one is **422** under the
  field) and Delete behind a confirm (`delete-occasion-template`). The template is read before the
  date is parsed, so a stranger gets 404 first.
- **Models:** `planning.internal.OccasionPageFactory` builds the list, detail and template pages,
  and `OccasionPickPageFactory` the pick sheet; `OccasionsPage`, `OccasionCard`,
  `OccasionTemplateRow`, `OccasionDetailPage`, `MenuLine`, `OccasionTemplatePage`, `MealLine`,
  `OccasionPickPage`, `OccasionForm` and `OccasionFormPage` are the records the templates read.
  Dates are formatted there, never in a template.
- **Templates:** `occasion/list`, `_row`, `detail`, `_menu`, `_pick`, `_pick_quick`, `pick`,
  `_save_template`, `template`, `_use_form`, `form`, `_form`, `_conflict`.
- **Tests:** `OccasionPagesTest` runs the routes of #112 through MockMvc (the list order, the form
  states, the tenant cases and the stale delete); `OccasionMenuPagesTest` and
  `OccasionTemplatePagesTest` the routes of #113; `OccasionModelsTest` and
  `OccasionMenuModelsTest` cover the records; the nine routes of #113 are rows in
  `TenantIsolationTests`. `OccasionPagesE2ETest` creates, views, edits and deletes an occasion, and
  `OccasionMenuE2ETest` builds a menu, saves it as a template and plans it again, both at phone and
  desktop size with screenshots under `build/e2e-screenshots/`.

## Ratings (#128)

Members rate what they ate (D27). `RatingController` in `feedback/internal` holds the routes; the
page models are `RatingPage`, `RatingForm` and `PromptPage`, built by `RatingPageFactory`; the
templates are `feedback/_rate.jte` (the form, which swaps itself), `rate.jte` (the same form as a
page, for a visit without JavaScript), `_stars.jte` and `_prompt.jte` (the card). `planning` may not
import `feedback` (the dependency runs the other way), so the plan page loads both pieces over htmx
instead of calling them. All five routes are registered in `TenantEndpoints` and open to every member.

| Route | What it does |
|---|---|
| `GET /feedback/prompt` | The "How did it go?" card: the latest meal of the last 7 days (today included) that this member has not rated, one at a time. An empty `200` body when there is none, or when the cookie below says "Not now" was pressed today. |
| `POST /feedback/prompt/snooze` | Sets the cookie `mm_rating_snooze=<today, ISO date>` (`Path=/`, `SameSite=Lax`, `Secure` on https, one day) and answers with an empty body. The cookie holds a date and nothing else. |
| `GET /feedback/slots/{id}` | The rating form of a slot (also a page of its own). |
| `POST /feedback/slots/{id}` (`thumb`, `stars`, `comment`) | Gives or changes the member's rating. A success shows the form again with a thanks line and sends `HX-Trigger: ratingSaved`. A refusal (no thumb, stars outside 1 to 5, a comment over 500 characters, a slot after today) is **422** with the same form, the message and the typed values. |
| `POST /feedback/slots/{id}/clear` | Takes the member's rating back; the form comes back empty, again with `ratingSaved`. |
| `GET /feedback/meals/{id}` | The "How it went" block of a meal's page (#132): thumbs up and down counts, the mean stars and the newest 10 ratings by display name. A meal of another household is 404. |

- **Plan page:** `plan/week.jte` has `<div id="rating-prompt" hx-get="/feedback/prompt" hx-trigger="load, ratingSaved from:body">`.
  The card has a link to the slot sheet (the same `sheetOpener` shape as a planned meal) and a
  "Not now" button. Saving or clearing a rating fires `ratingSaved`, so the card moves on to the
  next unrated meal, or comes back after a clear.
- **Meal page, "How it went" (#132):** `meal/detail.jte` holds an empty `#meal-history` section that
  loads `GET /feedback/meals/{id}` on `load`, so the meal page renders quickly and `catalog` never
  imports `feedback`. The block is `feedback/_meal_history.jte`; it shows the counts and the
  ratings, with no e-mail address, and the average stars only when someone gave stars.
- **Slot sheet:** for a slot dated today or earlier (`SlotEditor.past()`, from the `Clock`),
  `plan/_slot_editor.jte` adds `#rating-section`, which loads `SlotEditor.rateHref()` on `load`,
  above the note form. A later day has no such section.
- **Form:** `thumb` is two radio inputs drawn as 56 px touch targets (thumb down is the up icon
  turned upside down), `stars` is "no stars" and 1 to 5, and the comment is a textarea with a
  500-character limit. Values are parsed leniently (`RatingForm`): a thumb that is not `UP` or
  `DOWN`, or stars that are not a number, become a field error (422), never a 500. Under the form
  the other members' ratings are listed by **display name**, thumb, stars and comment; an e-mail
  address is never in the page model.
- **Order of checks:** the slot is looked up in the household first, so another household's slot
  is 404 on all three slot routes whatever was posted.
- **Tests:** `RatingPagesTest` drives all routes through MockMvc (the card and its snooze, save,
  change, clear, every refusal, the others' ratings, the sheet integration and the 404s);
  `RatingModelsTest` covers the form parsing and the page records; `RatingE2ETest` rates, changes
  and clears a meal and presses "Not now" at phone and desktop size, with screenshots in
  `build/e2e-screenshots/`.

## Print and share links (#131)

Two things on the plan page work on the week that is shown. Their controllers are in
`sharing/internal`: `PrintController`, and `ShareController` under `/plan/share`. All four routes
are registered in `TenantEndpoints` and are open to every member (D28, D29).

| Route | What it does |
|---|---|
| `GET /plan/print?week=2026-W45` | The print page: seven days of the household's week, with names, meal types, **slot notes** and occasions. A missing or bad `week` is the current week, as on the plan page. |
| `GET /plan/share?week=` | The content of the share sheet (htmx) or a page of its own (no JavaScript): the create form and the week's links. |
| `POST /plan/share` (`week`, `expiry`) | Makes a link. `expiry` is `1d`, `7d` or `30d`; anything else is 7 days. The answer is the sheet content with the **full address, shown once**, and `Cache-Control: no-store`. An 11th active link is **422** with the message and the same form. |
| `POST /plan/share/{linkId}/revoke` (`week`) | Revokes a link; the answer is the refreshed `#share-links` section. Another household's link is 404. |

- **Print page:** `sharing/print.jte` on `layout/bare.jte` (no shell, `data-theme="light"`, no
  footer) and the same `sharing/_days.jte` as the public page, with `showNotes = true`.
  `PrintPageFactory` reads through the checked services (`PlanningService`, `MealService`,
  `OccasionService`), so a non-member gets 404; the public page uses the unchecked reader and
  never has notes. Only the meal types that hold a meal are listed, and an empty day shows a dash
  (D30). The Print button (Alpine `printPage`) and the "Back to the plan" link are `print:hidden`.
  `app.css` has one small `@media print` block: `@page { size: A4 landscape }` and no dotted
  background.
- **Where the buttons are:** `plan/_week.jte` has a Print link (`#plan-print-week`) and a Share
  link (`#plan-share-week`) next to Reuse. They sit **inside `#plan-week`**, so their addresses
  follow the stepper. Share is a `sheetOpener` for the page-level `share-sheet`, which sits beside
  the other sheets in `plan/week.jte`.
- **The one-time link:** the raw token is in exactly one response, the one that creates the link,
  and only in its body (`sharing/_share_created.jte`): not in a redirect, a flash, the session, a
  header or a log. The address is built from the request (`ServletUriComponentsBuilder`), so Cloud
  Run's forwarded scheme and host apply. The Copy button is the Alpine `clipboard` component
  (`navigator.clipboard`, and a select-the-input fallback); a live region says "Copied". The list
  after it (`sharing/_share_list.jte`) shows each link's status badge (active, expired, revoked),
  its expiry, who made it and, for an active one, a Revoke `ui/_confirm`. It never holds a token or
  a hash.
- **Swap regions:** `#share-panel` (the whole sheet content, swapped by the create form) and
  `#share-links` (the list, swapped by Revoke). The revoke confirm sits inside the list, so the
  response that replaces the list also closes the dialog.
- **Tests:** `PrintPagesTest`, `SharePagesTest` (MockMvc, both fragment and page), `ShareModelsTest`
  (row mapping, the address, week codes), the four rows in `TenantEndpoints`, and
  `ShareLinkE2ETest` (create, copy, open in a fresh signed-out context, revoke, the dead link, and
  the print page with print media emulated, at phone and desktop size).

## Install hint (#126)

Phase 5's PWA item, kept next to the other Phase 5 pages. `layout/_install_hint.jte`, rendered once
above the page in the shell and driven by the Alpine component `installHint` in
`static/js/install-hint.js`, is an info alert. Where the browser fires `beforeinstallprompt` it
shows an Install button that calls the browser's prompt; on iPhone and iPad Safari (no prompt
exists) it shows "Tap the Share button, then choose Add to Home Screen.". It stays hidden when the
app already runs standalone, after `appinstalled`, and for 30 days after "Not now". The dismissal is one local key,
`mm_install_dismissed` (a timestamp), in `localStorage` inside try/catch; nothing goes to the
server. Whether the hint shows on a real phone is an owner check (#134), not covered by tests.

## App shell and navigation (R4, #79)

Every signed-in page is drawn inside the shell (`layout/_shell.jte`; `base.jte` chooses it when
`ctx.user()` is set). The shell is one Alpine component, `shell`, in `static/js/app.js`.
- **Phone (below 768 px):** a top bar (the brand mark, the household switcher pill and the avatar),
  the page, and a bottom tab bar (`layout/_tabbar.jte`, 64 px plus the safe-area inset). The
  avatar opens a small menu: the person's name, the language choice, the theme choice, the admin
  link for instance admins, and sign-out. The tab bar hides while a text field has focus, which on a phone means the
  on-screen keyboard is up. While something is
  pressed it stays hidden, so that it cannot come back over a button and take the tap (#203).
- **Desktop (768 px and up):** a sidebar (`layout/_sidebar.jte`, 248 px): the brand, the household
  switcher as a full-width row, a "Planner" section with the destinations (the current one is a
  violet row), and at the bottom the admin link (admins), the language choice, the theme choice, the collapse
  button and sign-out. Collapsed, the sidebar is 72 px of icons: each link keeps its name for screen
  readers and a tooltip. It starts collapsed below 1024 px. The choice is kept in `localStorage`
  under `mm.sidebarCollapsed`, for this browser only; every access is in try/catch because some
  browsers refuse storage.
- **Destinations** (`shared.web.NavDestination`): Plan (`/plan`, the week view; `/` only redirects, so it highlights no tab),
  Meals (`/meals`, the meal library, #88), Occasions (`/occasions`, #112) and Household
  (`/households`). Those four are always listed. The fifth, **Wizard** (`/assistant`, #161, wand
  icon), is listed only while `mm.ai.enabled` is on: `visible(ctx.assistant())` gets the setting from
  `ViewContext`, never from a static. A destination whose page is not built yet is left out the same
  way (a flag on the enum). `NavDestination.matching` picks the current tab from the request path, so
  `/households/members` highlights Household and `/` highlights no tab. `/recipes` (#204) is not a
  destination: it highlights Meals, and the Meals | Recipes switch moves between the two.
- **The household switcher** (`layout/_household_switcher.jte`) is in both shells. Its button opens
  a `ui/_sheet` (a bottom sheet on a phone, a centred dialog on a desktop) that lists **only the
  person's own households**, built from their memberships (`household.internal.HouseholdNavBean`).
  The current one is marked. Each other one is a small form that posts to
  `/households/{id}/switch`, which answers 404 for a household the person is not in. The switch
  ends on the home page. Escape closes the sheet and focus goes back to the button.
- **Sign-out** (`layout/_sign_out.jte`) is a POST form to `/logout` with the CSRF token as the hidden
  field `_csrf`, Spring Security's default parameter name. It is not a link, because a link would
  let any other page sign the person out.
- **Language:** the switch (`POST /language`, see "Translations (i18n)") sets the cookie `mm_lang`, and for a signed-in person
  it also saves `app_user.locale` (`identity.internal.StoredLanguage`, which implements
  `shared.i18n.LanguageStore`). At the next sign-in, `SessionCleanupOnSignIn` hands the stored value
  to `SignInLanguage`, which writes the cookie, so the choice follows the person to a new browser.
  A stored value this version does not support falls back to Hungarian.
- **Navigation is plain links**, so each destination is a full page load. Plan §4 asks for
  `hx-boost`; it is not used yet, because a page that answers a normal request with the whole
  page would be nested inside the content area when boosted.
- **Keyboard:** the segmented control (`ui/_segmented`) moves focus with the arrow keys, Home and
  End, through the Alpine `segmented` component; Enter follows the link as before.
- **Landmarks:** a skip link, `<header>` (phone only), `<nav aria-label="Fő navigáció">` (the tab bar
  on a phone, the sidebar on a desktop), `<main id="main">`.
- **Admin link:** the allowlist page (`/admin/allowlist`) stays reachable for instance admins from
  the sidebar (desktop) and the avatar menu (phone).
- **One gold mark on a phone (#83):** the current tab has the gold outline, so the top bar's avatar
  uses the `soft` tone (`brand-soft` with `brand-ink`) instead of the gold disc. Plan §3.1 allows one
  gold highlight per screen. The gold is judged at R9, on a real phone.

## Design system

The design system is in `src/main/jte/ui/` and in `src/main/css/app.css` (plan-ui-redesign.md §5). Tokens and themes come first, then the components, all shown on the style guide `/dev/ui`.

### Design tokens, themes and fonts (R1, #64)

`src/main/css/app.css` holds the redesign's colour tokens as CSS variables `--mm-*` (plan
§3.2, Appendix A). `:root` is **Moonlight** (light); `:root[data-theme="dark"]` is **Midnight**;
with `data-theme="system"` the OS preference picks one (the person's choice, R6, is below). The
variables are mapped into Tailwind with `@theme inline`, so the utilities exist: `bg-surface`,
`text-ink`, `border-outline`, `bg-brand`, `text-slot-ink`, `shadow-sticker-2`. The old green
`brand-50…800` scale is gone (R5d, #96): nothing used it once every page was restyled, and
`UiGuardTest` now fails on a `brand-<digit>` or `stone-` class, or a raw palette colour, in any
template or `app.js`, and on the old scale in `app.css`.

- Each theme's contrast is checked by `ContrastTokensTest`: every pair of Appendix C must meet
  its WCAG minimum in both themes, and the tests fail on a bad token. Change a colour and the
  test tells you which pair broke.
- Fonts: Baloo 2 (headings) and Nunito (text) are self-hosted `woff2` in `static/fonts/` (SIL
  OFL, see `FONTS.md` there). `app.css` declares them with `font-display: swap`, and
  `base.jte` preloads the two above the fold. Baloo 2 has Hungarian ő and ű in its own
  latin-ext file (weights 600-800), so one family draws a whole heading; Nunito stays next in
  `--font-display` only as a safety net, then the system faces (#130). `FontFallbackTest` and
  the E2E `FontFallbackE2ETest` prove the chain. Neither font has `tnum`, so digits are
  proportional.
- The page background is `surface` with a faint dot pattern (one `radial-gradient` in `app.css`).
  The dots and the colour show on every page: R4 removed the old `bg-stone-100` utility from
  `<body>`, which had been overriding the base rule.
- `<html data-theme>` and the two `theme-color` metas (light `#6d3fe0`, dark `#130c2e`) are in
  `base.jte`. The theme is the person's choice (R6, below).

### Theme preference (R6, #87)

The theme is **light** (Moonlight), **dark** (Midnight) or **system** (follow the device's
`prefers-color-scheme`, the default). It is kept in the cookie `mm_theme`, like `mm_lang` (UI-D8). Unlike the language, which is stored per user since #79, the theme is kept per
browser only; saving it per user in the database is not done yet.

- **The server only reads it.** `ViewContextAdvice` turns the cookie into `ViewContext.theme()`
  (`shared.web.Theme`; a missing or unknown value is `system`), and `base.jte` writes
  `<html data-theme="…">` from it, so the first paint already has the right colours and nothing
  flashes. The sign-in and error pages share `base.jte`, so they follow the cookie too. The two
  `theme-color` metas get a `media` value from `Theme.themeColorMedia`: for `system` each applies
  to its own colour scheme; for an explicit choice only the chosen one applies, so the browser's own
  bars match the page even when the device prefers the other scheme.
- **The browser writes it.** The theme control (`layout/_theme_switch.jte`, three buttons made by
  `layout/_theme_button.jte`: Light, Dark, System) sits in the phone's avatar menu and in the
  desktop sidebar (labels become screen-reader-only and the buttons stack when the sidebar is
  collapsed). The Alpine component `theme` in `app.js` sets the cookie (`Path=/`, one year,
  `SameSite=Lax`, `Secure` on https, not `HttpOnly` because the script writes it), flips
  `data-theme`, moves the metas' `media` and sets `aria-pressed` on every theme button, so the
  phone's and the desktop's copies agree. No request is sent, so there is no state-changing GET and
  no CSRF question. The server renders `aria-pressed` from the cookie.
- **CSS:** no change was needed. `:root` is Moonlight, `[data-theme="dark"]` is Midnight, and the
  `prefers-color-scheme: dark` block applies only when `data-theme` is neither `light` nor `dark`,
  so an explicit choice beats the device.
- **Tests:** `ThemeTest`, `ViewContextAdviceTest` and `AppShellPagesTest` cover the
  cookie, the fallback and the markup. `ThemePreferenceE2ETest` loads the sign-in page with
  JavaScript off and each cookie value (so `data-theme` must come from the server's HTML), then
  chooses each theme in the real shell at 390 and 1280 px with the device set to dark, reloads, and
  checks the cookie's attributes.

### Icons, buttons and the style guide (R2a)

The first pieces of the design system in `src/main/jte/ui/` (plan-ui-redesign.md §5). They use the
colour and shape utilities of the design tokens (R1).
- `ui/_icon.jte`: the 32 icons of Appendix B as inline SVG, one `size` and a `filled` flag (only
  the sparkle is filled). The names are the enum `shared.web.IconName`. Icons are decorative
  (`aria-hidden`); the text next to them, or an `sr-only` label, says what they mean.
- `ui/_button.jte`: `primary`, `secondary`, `ghost` and `danger`, in sizes `sm` (36 px), `md`
  (44 px), `lg` (54 px) and `icon` (44 × 44). `busy` shows a spinner and disables the button; an
  htmx request in flight (`htmx-request` class) shows the same spinner, so a second click does
  nothing. Extra attributes such as `hx-post` come as a map.
- `ui/_fab.jte`: the gold add button. With `floating` it sits above the phone's bottom tab bar
  and is hidden from `md` up.
- `dev/ui.jte` (`DevUiController`, `/dev/ui`): the living style guide. It shows every icon, every
  button variant in every size and state, and the add button in both forms. It exists only in the
  `dev` profile (`task serve`), it needs a sign-in like every page, and production answers 404.
  The sections `dev/_content.jte`, `_forms.jte` and `_overlays.jte` are filled (R2b, R2c, R3). To
  see both themes, use the theme buttons in the shell (R6).

### Content and status components (R2b)

The content and status fragments of `src/main/jte/ui/` (plan-ui-redesign.md §5), all on the
design tokens (R1) and shown in every state on `/dev/ui`:
- `ui/_badge.jte`: a short state label (Owner, Member, Current, Today) in seven `tone`s:
  `neutral`, `brand`, `accent` (a gold fill with indigo text, because gold is never text),
  `success`, `warning`, `danger`, `info`. A badge is a `span`; it is never a control.
- `ui/_chip.jte`: a filter pill button with `aria-pressed`. Selected is a violet fill with a
  check icon, so the state is not colour alone. It is 44 px tall (the touch minimum).
- `ui/_slot_chip.jte` and `ui/_slot_dot.jte`: one meal type, `slot` = `BREAKFAST`, `LUNCH`,
  `DINNER` or `SNACK` (the order of the day). The chip always shows the icon and the word; the
  dot is a 12 px mark, or a 36 px disc with the icon for a lone marker. A dot beside a word is
  decorative; a lone dot takes an `aria-label`. The `slot-*` classes in `app.css` set the colour
  variables, so one set of utilities serves the four types.
- `ui/_card.jte`: a surface with the outline and the medium sticker shadow, in `default`,
  `accent` (occasions only) and `selected` variants. One link inside may stretch over the whole
  card (`after:inset-0`).
- `ui/_row.jte`: a list item of at least 60 px with a dashed separator, so a list is a `ul` in a
  card with `li` rows. A selected row always comes with a Current badge.
- `ui/_avatar.jte`: a disc with one or two initials (`sm` 32 px, `md` 44 px). `tone` is `gold` (the
  default, a gold fill) or `soft` (`brand-soft` with `brand-ink`, for a screen that already has its
  gold mark, such as the phone top bar). The caller computes the initials; the avatar is decorative because the name beside it says who it is.
- `ui/_alert.jte`: an icon, a bold title, one sentence and an optional action. `success` and
  `info` are `role="status"`; `warning` and `danger` are `role="alert"`. There are no toasts.
- `ui/_empty.jte`: the empty state, a gold-outlined round icon with two sparkles, an `h2`, one
  sentence and the actions the caller passes (one primary, at most one ghost).
- `ui/_skeleton_rows.jte`: placeholder rows for a list that loads for more than about 300 ms. The
  region is `aria-busy` with a screen-reader label, and the rows pulse (not under reduced motion).

The texts come from `messages_*.properties`: the slot words (`slot.*`), the skeleton label
(`ui.skeleton.loading`) and the style guide's own texts (`dev.content.*`). The tests in
`ContentComponentsPageTest` read each state from the page, and no new fragment may use a raw
palette class (`brand-700`, `stone-*` and the like).

### Form components (R2c)

The form controls of the design system are in `src/main/jte/ui/` (plan-ui-redesign.md §5). Each
takes typed parameters and translated text from the caller, and carries no text of its own. They
are all on `/dev/ui` in `dev/_forms.jte`, in every state.
- `ui/_field.jte`: a labelled text input, 48 px high with 16 px text. The label is always visible.
  `hint` is a help sentence under the input. `error` is a message already translated: it sets
  `aria-invalid`, a red border and an alert icon with the sentence. The hint and the error are
  linked from the input with `aria-describedby` (the ids are `<id>-hint` and `<id>-error`), so a
  screen reader reads them after the label.
- `ui/_select.jte`: the same frame around a native `<select>`, so the phone shows its own list.
  `options` is a list of `FormOption` (value and label), `selected` is the value shown.
- `ui/_search.jte`: a pill with a search icon in front. Its label is visually hidden, because the
  placeholder and the icon say what the field is for. It has no error state, since a search is
  not a rejected form. `attrs` carry the htmx wiring (`hx-get`, `hx-trigger`).
- `ui/_segmented.jte`: two to four segments, each a `SegmentOption` (value, label and the address
  it links to). The active segment has the violet fill, a check icon and `aria-selected`. Given a
  `target` (a CSS selector such as `#content`), each segment fetches its address into that target
  and pushes the URL, so Back and reload work; with `target` null the segments are plain links,
  which is what the style guide uses. The arrow keys move focus between the segments (Left and
  Right wrap around, Home and End go to the ends) through the Alpine `segmented` component in
  `app.js`; they do not follow a link, so Enter or Space still does that.
- **The 422 state:** a rejected form returns the same fragment with status 422, the message in
  `error` and what was typed (`value`, or `selected` for a select) passed back, so nothing the
  person entered is lost. The style guide shows a field and a select in that state.
- The helpers `HtmlAttributes.describedBy` and `HtmlAttributes.htmxFetch` build the attributes,
  so the fragments never write them by hand. Tests: `FormComponentsPageTest` reads every state
  from the `/dev/ui` HTML, `DescribedByTest` and `HtmxFetchTest` cover the helpers, and
  `UiGuardTest` checks the text and the CSP rules of the templates.

### Combobox (#156)

`ui/_combobox.jte` is a multi-select with removable chips, a search input and a list that htmx
loads. It follows the WAI-ARIA "Combobox with listbox popup" pattern. The meal form uses it for
ingredients; the style guide shows it empty, with chips and with an error. The Tags field does not
use it: it has no chips (see "Suggesting text field" below).
- **Parameters:** `id` (the input's id; the list is `<id>-listbox`), `name` (the form field of the
  chips), `label`, `hint`, `placeholder`, `chosenLabel` (names the chip list), `removeLabel` (a text
  with `{0}` for the chip, for example `ctx.t("meal.form.ingredients.remove", "{0}")`), `searchUrl`,
  `selected` (the chips to draw, `ComboChip(value, label)`: the value is what the form posts, the
  label what the chip shows; an ingredient has the same text for both, a recipe file its Drive id and
  its name), `allowNew`, `include` and `error`. The component carries no text of its own.
- **`allowNew` and `include` (#203):** `allowNew = true` (the ingredients) lets Enter and the "Add"
  row create a chip from typed text. `allowNew = false` makes the field strict (`data-strict="true"`
  on the root): only a listed row can be chosen, typed text that matches no row does nothing, and a
  row carries `data-value` (posted) beside `data-label` (shown). Chip values are compared exactly
  when strict (a file id is case-sensitive) and ignoring case and accents otherwise. `include` is an
  htmx selector (or `null`) of one more field sent with each search; the recipe picker sends the
  meal's name, never the whole form. A second mode, `data-submit` on a form that wraps the
  component, makes choosing a row post that form (the file id in its hidden `file` input) instead of
  adding a chip; the "Add recipe" sheet uses it with an always-visible list.
- **ARIA:** the input is `role="combobox"` with `aria-expanded`, `aria-controls` (the list's id),
  `aria-autocomplete="list"` and `aria-activedescendant`; the list is a `role="listbox"` of
  `role="option"` rows, and the highlighted row has `aria-selected="true"`. Focus never leaves the
  input. The error and hint are linked with `aria-describedby`.
- **Keyboard:** ArrowDown and ArrowUp move the highlight, Enter picks it (or, with text typed and
  nothing highlighted, adds that text), Escape closes the list, Backspace in an empty field removes
  the last chip, Tab closes the list.
- **Why the chips are hidden inputs:** each chip is a list item holding a hidden `<input
  name="…" value="…">`. The form post and the 422 re-render therefore carry the chips with no script
  state to rebuild. The Alpine `combobox` component (`app.js`, named methods only: `open`, `close`,
  `move`, `choose`, `add`, `pick`, `removeChip`, `backspace`, `onKeydown`) only clones a chip from an inert
  `<template>` or removes one.
- **htmx:** the input has `hx-get=searchUrl`, `hx-trigger="input changed delay:150ms, focus"` and
  `hx-sync="this:replace"`, so an older answer never overwrites a newer one. Options already chosen
  are hidden after each swap. A click on the list is handled by one listener on the list (event
  delegation), and `mousedown` on the list is cancelled so the input keeps focus and the click is
  not lost.
- **Tests:** `FormComponentsPageTest` (the ARIA wiring and the states), `IngredientOptionsPageTest`
  (the list and the form), and the browser tests `IngredientPickerE2ETest` (pick, search, add, save
  at phone and desktop size) and `RecipePickerE2ETest` (the strict mode and the sheet).

### Suggesting text field (#174)

`ui/_suggest_field.jte` is a plain text input that holds a comma-separated string and offers the
household's existing values in a listbox. The meal form uses it for Tags; the style guide shows it
empty and with an error. It only suggests: nothing is blocked and nothing becomes a chip.
- **Parameters:** `id`, `name`, `label`, `hint`, `value`, `error`, `searchUrl` and `listLabel` (names
  the listbox). The component carries no text of its own.
- **ARIA:** the same pattern and tokens as the combobox: `role="combobox"` with `aria-expanded`,
  `aria-controls`, `aria-autocomplete="list"` and `aria-activedescendant`, a `role="listbox"` of
  `role="option"` rows, `aria-selected` on the highlighted row, focus staying in the input.
- **Keyboard:** ArrowDown and ArrowUp move the highlight, Enter picks it (with no row highlighted
  Enter submits the form as usual), Escape closes the list, Tab closes it.
- **Current segment:** the Alpine `tagSuggest` component (`app.js`, named methods only) works on the
  text between the commas around the caret. An `htmx:configRequest` listener replaces the request's
  `tags` parameter with `q` = that segment, so the server never sees the whole field. Picking a row
  replaces that segment with the tag's exact spelling and adds ", ", keeps the other segments, and
  closes the list; setting the value in script fires no input event, so no new search starts until
  the person types. Tags already in the other segments are hidden from the list.
- **Tests:** `TagOptionsPageTest` (the rows, the tenant rule, the ARIA wiring on the form),
  `MealServiceTest` (ordering, folding, the cap of 10), and the browser test
  `TagSuggestionsE2ETest` (pick by tap and by keyboard, type a new tag, save, at 390 and 1280 px).

### Sheet and confirm dialog (R3, #75)

Two overlays built on the native `<dialog>` element (plan-ui-redesign.md §5, UI-D6), so the browser
does the heavy part: `showModal()` makes the page behind inert, puts the dialog in the top layer
and closes it on Escape.
- `ui/_sheet.jte`: a bottom sheet on a phone, with a grabber to drag down, and a centred dialog
  from `md` up. It takes an `id`, the `title` (which names the dialog for screen readers), a
  `trigger` (the control that opens it, which must have `x-on:click="show"`) and the `body`, which
  htmx may load into. `closable` adds an X button. `role` is `dialog` or `alertdialog`.
- `ui/_confirm.jte`: a destructive question. It is always a centred alert dialog, even on a phone,
  with a `Cancel` button and a `danger` action. The action's `attrs` hold the request it sends
  (`hx-post`), or `x-on:click="hide"` when nothing should be sent.
- The Alpine component `sheet` in `static/js/app.js` adds what the browser does not do reliably:
  Tab and Shift+Tab stay inside the dialog, focus goes back to the control that opened it when it
  closes, and a drag down on the grabber closes a phone sheet (released past a third of its
  height, at most 120 px; a short drag springs back). A click on the backdrop closes it too.
  Chrome fires the dialog's `close` event a frame after the dialog has closed, so by then focus may
  already have moved on: a keyboard user who pressed Enter on the next control, or the conflict
  banner's Reload link. The component therefore gives the opener focus only when focus was lost
  (it is on the page body); otherwise it leaves focus where it went. Before this check, a quick
  Enter on a meal right after closing the pick sheet sent focus back to the add link, which
  reopened the pick sheet instead of the slot sheet.
- Rules for callers: a sheet is never opened from a sheet, and a confirm dialog must sit outside
  any region that htmx swaps, or the swap removes the open dialog.
- `/dev/ui` shows both in `dev/_overlays.jte`. `SheetAndConfirmE2ETest` drives them from the
  keyboard at phone and desktop size, and swipes the phone sheet closed.

## Styling: Tailwind

The standalone CLI (no Node) compiles `src/main/css/app.css` into
`src/main/resources/static/css/app.css`. That output is generated and git-ignored.
- `task serve` runs `tailwindcss --watch` next to the app, and in the `dev` profile the app
  serves static files straight from `src/main/resources/static`, so a class change shows after a
  browser reload without restarting anything.
- `./gradlew build` runs the CLI once, minified (Gradle task `tailwindBuild`, before
  `processResources`). Without `task install` it stops with "run `task install`".
- Tailwind v4 is configured in CSS (`@theme`, `@source`), there is no `tailwind.config.js`. It
  only looks for class names in the templates and in `app.js`.

## Client-side JavaScript (all local, no CDN, no build step)

`src/main/resources/static/js/`:
- `htmx.min.js` 2.0.11 and `alpine-csp.min.js` 3.17.5 (Alpine's CSP build). Versions, source and
  SHA-256 are recorded in `VENDORED.md` next to them.
- `app.js` (ours): registers the Alpine components: `menu` (the avatar menu), `shell` (the sidebar's
  collapsed state and the tab bar's keyboard hiding, R4), `segmented` (arrow keys for the segmented
  control, R4), `weekKeys` (the week stepper's arrow keys, #97), `clipboard` (the Copy button of a new share link, #131), `sheetOpener` (a control that opens a page-level sheet, #98), `theme` (the cookie and `data-theme`, R6) and `sheet` for the R3 dialogs, which
  keeps focus inside and restores it on close.
  It also adds the CSRF header to htmx
  requests from `<meta name="_csrf">` tags, and redirects to `/` on an htmx 401/403.
- `sw-register.js` registers the service worker and notes the page's language for the "starting up" page.
- `starting.js` runs only on the "starting up" page (#212, see "PWA shell").

The layout configures htmx for the strict CSP through a `htmx-config` meta tag: no `eval`, no
script tags in swapped content, no injected `<style>`, no history snapshots in localStorage, and
a history miss reloads the page (`refreshOnHistoryMiss`).
Why no inline script anywhere: see "Security headers" below. Alpine's CSP build cannot evaluate
expressions like `open = !open`, so a template only names a component (`x-data="menu"`,
`x-on:click="toggle"`) and the logic lives in `app.js`.

## Translations (i18n)

- Texts live in `src/main/resources/messages_hu.properties` (default) and
  `messages_en.properties`; a template writes `${ctx.t("plan.week.title", …)}`. Placeholders are
  `{0}`, `{1}` (apostrophes must be doubled).
- `shared.i18n.Messages` is the helper (public API of the `shared` module). A missing key throws
  on purpose.
- The language buttons (in the shell, or the anonymous header) are small forms that `POST` to
  `/language` with the `_csrf` field. `LanguageController` stores the choice in the cookie `mm_lang`
  (one year, `HttpOnly`, `SameSite=Lax`) and answers `303` back to the page the person came from: the
  path and query of the `Referer`, only when it is from this host, otherwise `/`. The browser's
  `Accept-Language` is ignored: Hungarian is the default. Anything other than hu/en is ignored.
  `/language` is in `PUBLIC_PATHS` because anonymous visitors switch language too (CSRF still
  applies). A `?lang=` query on a GET does nothing any more (#83).
- **Per user (R4, #79):** for a signed-in person the choice is also saved in `app_user.locale`, and
  it is applied again at the next sign-in, on any browser (see "App shell and navigation").
  Anonymous switches change only the cookie. Because the switch is a CSRF-protected POST, another
  site cannot change a person's stored language.
- Guard tests (`UiGuardTest`): both bundles have the same keys and placeholders, every
  `ctx.t("key")` in a template exists, no template contains hard-coded visible text, and no
  template or `app.js` uses an old or raw palette colour.

## Security headers

`shared.web.SecurityHeadersFilter` adds, to every response (including errors and static files),
a Content-Security-Policy without `unsafe-inline`/`unsafe-eval` (everything must come from our own
origin, `frame-ancestors 'none'`), `X-Content-Type-Options: nosniff` and
`Referrer-Policy: same-origin`. It is a plain filter that runs before Spring Security's chain, so
login redirects and 401/403 answers carry the policy too; Spring Security adds `X-Frame-Options` and
HSTS. Consequences for templates: no inline `<script>`, no `onclick=`-style
handlers, no `style=` attributes (`UiGuardTest` checks it).

**CSRF:** the layout writes `<meta name="_csrf">` and `<meta name="_csrf_header">` only when a
`CsrfMetaSource` bean exists. `identity.internal.SecurityConfig` publishes it (#12), so every page
rendered through Spring Security has them and `app.js` sends the header on htmx requests.

## The wizard on the plan page (#160)

The assistant is called **Varázsló / Wizard** in the UI and every one of its buttons carries the
`wand` icon. It is off unless `mm.ai.enabled` is true (the `fake-ai` profile turns it on with a
scripted model, for tests, `task serve` and the browser tests). The look is `plan-ui-redesign.md`
Appendix D; the routes are in `assistant/internal/AssistantController`.

- **How it gets onto the plan page.** `planning` cannot import `assistant`, so the plan page holds
  three empty loaders (`hx-trigger="load"`) that fetch fragments from the assistant: the "Suggest my
  week" button (`GET /assistant/entry?week=…`, which also shows the hint line
  `assistant.suggest.week.hint` when the week has nothing planned), a success note
  (`GET /assistant/notice`, read once from the session after an accept) and, in the meal-pick sheet,
  the "Ask the wizard for ideas" row (`GET /assistant/slot?date=…&slotType=…`). With the assistant off
  all three answer 204 with no body, so nothing shows; every other `/assistant/**` route is 404
  (`AssistantGate`).
- **Suggest my week.** The button opens `assistant-sheet` (a right-hand panel from `md` up, a bottom
  sheet on a phone). Step 1 is a text area (at most 1 000 characters; longer is a 422 under the field,
  the text kept, no model call), four quick-request chips (less meat, quick meals, more vegetable
  stews, leftover-friendly; the server maps the four known `hint` values to text in the member's
  language and ignores any other) and the one-line note that the request goes to Google Gemini.
  Step 2 is the waiting state (twinkling wand, three grey day cards, Cancel, which closes the sheet
  and aborts the request). Step 3 is the draft by day: library meals as rows, ideas as dashed cards
  with "Add to meals", a remove button on each, a follow-up form ("Change something?") and a sticky
  footer with the accept choice ("Fill empty slots" or "Replace the week", the latter behind the
  confirm dialog), Discard and the primary button. Nothing reaches the plan before Accept. An idea from
  a recipe file (#229) has a "Recept" badge and a link that opens the file (`_recipe_link.jte`) instead
  of ingredients; while there is one, the line `#assistant-new-meals` in the footer (and the replace
  confirm) says how many meals accepting makes. If a recipe cannot become a meal, the answer is the
  unchanged draft with an alert that says why (422).
- **Fill in from the recipe (#231).** The meal form has an empty place (`#recipe-fill-slot`) that loads
  `/assistant/recipes/entry`. The button (`assistant/_recipe_fill.jte`) shows only while a recipe chip is in
  the form, sends only the linked files, and with several asks which one to read. The answer lists what was
  found; the Alpine component `recipeFill` hands the names to the fields as a `propose` event, and
  `combobox` and `tagSuggest` add what they do not have yet (a suggested chip has a dashed border). Nothing
  typed is lost and nothing is saved. Errors have no "Try again" button, which would submit the meal form.
- **Recipes in the pick sheet and the occasion menu (#229).** A recipe file without a meal is a dashed row
  or card with the same badge. Choosing it posts to `/assistant/slot/recipe` or
  `/assistant/occasions/{id}/recipes`, which makes the meal and plans it in one step and redirects like the
  planner does. A refusal (422) replaces only that row with an alert (`_recipe_problem.jte`), so the other
  suggestions stay.
- **After Accept.** The browser goes to the week (`HX-Redirect`, plus `HX-Refresh` when it is already
  there) and `#assistant-notice` says how many meals went in and how many ideas were left out. A
  second accept of the same draft is a 409 banner in `#plan-conflict`.
- **Errors** are alerts inside the form, each its own translated sentence: the monthly cap (warning,
  429, no button), the model unavailable (danger, 503, with "Try again") and the validation message.
- **One slot.** In the pick sheet the wizard row asks for up to three library meals for that slot;
  each comes with the pick sheet's own "plan this" form (`POST /plan/slots`) and the model's reason.
- **Shared pieces this added:** `ui/_check_chip.jte` and the `multiline`/`rows` variant of
  `ui/_field.jte` (both on `/dev/ui`), the `side` option of `ui/_sheet.jte`, the `mm-twinkle`
  animation in `app.css`, and in `app.js` the abort-on-close line, the `assistant-close` event
  (Discard) and the focus handler for the swapped sheet body. `sw.js` is at cache `mm-static-v6`.
- **Tests:** `AssistantPagesTest` (the whole flow with the scripted model: entry, chips, the 1 000 and
  1 001 character edge, cap and unavailable alerts, escaping of hostile model text, follow-up, remove,
  add idea, merge and replace, second accept, strangers' drafts), `AssistantOffPagesTest` (204 and
  404 while off), `TenantIsolationTests` (every route is registered in `TenantEndpoints`) and
  `AssistantE2ETest` at phone and desktop size, with screenshots in `build/e2e-screenshots/`.

## The Wizard chat and the occasion menu (#161)

The Wizard has a fifth navigation item, `/assistant` (`nav.assistant`, wand icon), shown only while
the assistant is on (see the destinations above). Its design is Appendix D.5 and D.6 of
`plan-ui-redesign.md`.

- **The chat page** (`assistant/chat.jte`, inside the shell at reading width). The header holds the
  title and "New conversation" (a form that posts to `/assistant/chat/reset` and empties the thread).
  Member messages are right-aligned on `brand-soft`; the wizard's answers are left-aligned with the
  outline. There are no avatars; each bubble starts with a screen-reader "You:" or "Wizard:". Replies
  are plain text (`whitespace-pre-line`), escaped by JTE. The empty state (`_chat_empty.jte`) has
  three starter chips, each a small form that posts its text as the message.
- **Sending.** The composer (`_chat_composer.jte`) is sticky at the bottom, above the tab bar on a
  phone. A reply appends its bubbles to `#chat-thread` (`hx-swap="beforeend show:bottom"`) and
  replaces the composer out of band, so the field is cleared on success and keeps the text after an
  error. A 422 (over 1 000 characters) shows its sentence under the field; a spend cap (429) or an
  unavailable model (503) shows an alert in the thread. `#chat-waiting` is a sibling of the thread and
  shows while the request runs (`hx-indicator`); `hx-disabled-elt` locks the field and the button.
- **The composer's Alpine component** `chatComposer` (`static/js/app.js`) counts the characters and
  shows the count from 800 (`assistant.chat.count` with `#` for the number); Ctrl or Cmd + Enter
  submits. Plain Enter starts a new line. Every handler is a named method (the CSP build of Alpine).
- **Occasion menu.** The occasion page loads `GET /assistant/occasions/{id}/entry` on opening
  (`#occasion-menu-suggestions-slot`, in `occasion/detail.jte`). The answer is the "Menüjavaslat" button
  (`assistant/_menu_suggestions.jte`). Its result lists up to six library meals, each with the
  planner's own "Add to menu" form (a plain POST to `/occasions/{id}/menu`), and up to three ideas as
  dashed cards. "Add to meals" creates the library meal and replaces the card with a line
  (`_menu_idea_added.jte`). Nothing in this flow edits a menu by itself.
- **Session only.** The conversation is kept in the signed-in session, never in a table, and "New
  conversation" clears it. A sign-out or an expired session drops it.
- **Tests:** `AssistantChatPagesTest` (the nav item, the starters, the history carried by the session
  cookie, the 20-turn cap, 1 000 and 1 001 characters, failure and cap alerts, blank messages, escaped
  markup), `AssistantOccasionPagesTest` (the loader, the suggestions, invalid ids dropped, adding a
  suggestion to the menu and an idea to the library, another household's occasion 404, a bad answer,
  the cap), `AssistantOffPagesTest` (nothing of the chat or the loader while off) and `NavDestinationTest`
  and `ViewContextAdviceTest` (the Wizard's flag). The browser test is `AssistantChatE2ETest`.

## Sign-in page (#12)

`login/page.jte` (served by `identity.internal.LoginController` at `/login`, the only page an
anonymous visitor sees; restyled in R5a, #85) is one centred card outside the shell: the wizard
brand mark with two sparkles, the wordmark as the `h1`, a tagline, one large primary link "Sign in
with Google" to `/oauth2/authorization/google` (an anchor styled like the `lg` primary button) and
a quiet line that only invited accounts get in. `?error` shows a `danger` alert (cancelled consent)
and `?logout` a `success` alert above the button. A refused
account does not come back here: it gets the 403 error page. A person who is already signed in is
sent to `/`. Sign-out is the shell's button (a POST to `/logout`, see "App shell and navigation").

## PWA shell (D5)

`manifest.webmanifest` (served as `application/manifest+json` by `ManifestController`), icons in
`static/icons/` (`favicon.svg`, 192, 512, maskable 512, `apple-touch-icon`: a cartoon wizard on a
gold tile, generated by `scripts/generate-icons.py`), `static/favicon.ico` for browsers that ask
for it, and `sw.js` (cache `mm-static-v9` since #212), which only caches `/css`, `/js`, `/icons`,
`/fonts` and the manifest (stale-while-revalidate). The manifest's `theme_color` is `#6d3fe0`
and its `background_color` is `#f8f5ff`, the Moonlight brand and stage. It never caches htmx fragments or a page with data, and there is no offline
mode. The one page it keeps is described next. While developing, tick "Update on reload" in the browser's dev tools, or a cached old
stylesheet will confuse you. Chromium reports the manifest as installable; installing on a real
Android/iOS phone is still a manual check (see the owner checks at the end of this page, #134).

The manifest also has `categories` (food, lifestyle) and three `shortcuts` (Terv, Ételek,
Alkalmak, pointing at `/plan`, `/meals`, `/occasions`, with `icon-192.png`). `base.jte` adds the
iOS home-screen metas (`apple-mobile-web-app-capable`, `-title`, `mobile-web-app-capable`) and a
meta description. The service worker never caches `/share/...` (D28);
`PwaAssetsTest.serviceWorkerPatternNeverMatchesSharePaths` fails if its pattern could match.

### The "starting up" page (#212)

After a quiet period the app sleeps, and waking it takes several seconds. The browser would show
nothing in that time, so the service worker steps in:

1. When the worker is installed, it stores a copy of `GET /starting` and the files that page loads.
2. A page load that gets no answer within two seconds, or an error from Cloud Run itself, is answered
   with that copy. The address bar keeps the wanted address.
3. The page (`starting/page.jte`, `starting.js`) asks `/actuator/health` every two seconds. When the app
   answers, it tells the worker and loads the wanted address. After 90 seconds it stops and offers
   "Try again", so a forgotten tab never keeps the app awake.

What makes it safe: the copy is the same for everybody, has no personal or household data, and starts
no session. It holds both languages, and the script picks the language of the last page and the theme
from its cookie. It never appears for share links, the sign-in round trip, form posts or htmx requests,
and the app's own error pages are never replaced. On a slow connection the worker lets the reload
through, so the page cannot send itself round in circles.

It cannot help on somebody's very first visit, because the worker is not installed yet.

## Owner checks for a big UI change (#134)

These need a real phone and a real browser, so no test can do them. The owner did the phone checks on
2026-11-03 and v1.0.0 was released the same day (no Lighthouse score was written down). The list stays
here for the next time the install, share or print pages change a lot:

- **Lighthouse on a phone:** accessibility score 95 or more, and the PWA check reports the app as
  installable.
- **Install on a real phone:** the install hint shows, the app installs to the home screen, and a
  home-screen shortcut (Terv, Ételek, Alkalmak) opens its page.
- **Share link:** create a link from the plan and open it in a signed-out window; revoke it and
  check that the page now says the link is not found. Then wait for a one-day link to expire and
  check the same.
- **Three accounts:** a person in another household, a member and the owner each see only what
  their role allows (the tenant check, D8).
- **Print preview:** `/plan/print` shows the week's names, notes and occasions without the Print
  and Back buttons, and the pages fit the A4 landscape sheet the print CSS asks for.


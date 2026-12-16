---
paths:
  - "src/main/resources/db/**"
  - "src/main/java/**/internal/*Entity.java"
  - "src/main/java/**/internal/*Repository.java"
  - "src/main/resources/application*.yml"
---

# Persistence: entities, Flyway, H2 vs Postgres

- **Flyway owns the schema**; Hibernate runs with `ddl-auto=validate`. Never edit an applied
  migration; add a new `V<n>__<description>.sql`.
- Locations: `db/migration/common/` (portable SQL, runs on H2 and Postgres) and
  `db/migration/postgresql/` (Postgres-only: `CREATE EXTENSION vector`, vector columns,
  partial indexes). The `postgres` profile adds the second location. Keep version numbers
  unique across both folders.
- **H2 runs in PostgreSQL mode** (in memory, `dev` profile) for fast tests and `task serve`; Testcontainers Postgres is the
  source of truth and runs in CI. If something only works on H2, it's a bug.
- **Tenant scoping:** every table with household data has `household_id NOT NULL` + FK + index.
  A join table (`meal_tag`) carries `household_id` too, with composite foreign keys
  `(…_id, household_id)` to each side; the parent table gets a `unique (id, household_id)` for
  that. The database then refuses a link across households, whatever the code does.
  Repository methods take the household id explicitly (`findByIdAndHouseholdId`), and a missing
  row means 404 — never fetch by id alone and check afterwards.
- `ingredient_seed` (V12, D31) is the one table **without** `household_id`: a global, read-only
  starter list of ingredient names that the picker suggests from. Never write to it from code, and
  never join household data through it. `tag` and `ingredient` rows are created with `NameWriter`
  (`ON CONFLICT DO NOTHING`, then look up), not look-up-then-save, so two people adding the same
  new name at once both succeed.
- Postgres-only assistant tables (`meal_embedding`, V14, #158) live in `db/migration/postgresql/`
  and are read and written only through `assistant.internal.EmbeddingStore`, always filtered by
  `household_id`; the table is derived data, rebuilt lazily from the meals.
- `assistant_draft` and `assistant_draft_item` (V15, common, #159) hold the assistant's short-lived
  drafts (purged after 7 days when a new one is stored). The item carries `household_id` with
  composite foreign keys to its draft and, when `meal_id` is set, to `meal`; a check requires
  exactly one of `meal_id` and `idea_name`. `idea_recipe_file_id` (V17, #229) is the Drive file an idea
  comes from, set only with `idea_name`; the code keeps that rule, not a check, so that the previous
  release can still turn such an idea into a meal (D13). A draft changes status only through the conditional
  update `DraftRepository.claim`.
- `meal_recipe` and `recipe_folder` (V16, common, #198, Phase 8) hold the Google Drive recipe files.
  `meal_recipe` has primary key `(meal_id, file_id)`, a copy of the file's `name` and `mime_type`, a
  `position` (the order they were added), `household_id` and a composite foreign key
  `(meal_id, household_id)` to `meal` (`ON DELETE CASCADE`), so the database refuses a link across
  households; `ix_meal_recipe_household_file` serves "which meals use this file". `recipe_folder` has
  one row per household (the connected Drive folder; `folder_id` is unique across households) and
  is mapped and written only by the `recipes` module. The old web link
  `meal.recipe_url` (V6) was dropped in V18 (#206), a release after the code stopped using it (D13).
  File ids and names are household data: never log them. **A change of a meal's links raises the
  meal's `version` although no `meal` column changed** (#241): an `edit` that changes only tags,
  ingredients, occasion types or files, and `addRecipe` / `removeRecipe`, call
  `EntityManager.lock(meal, PESSIMISTIC_FORCE_INCREMENT)`, which updates the version at once.
  **Every change to a meal first locks its row** with `MealRepository.findForUpdate`, before it reads
  the links, so two changes at once run one after the other. A new method that changes a meal does
  the same; reads use `findByIdAndHouseholdId`. (`OPTIMISTIC_FORCE_INCREMENT` raises it only at commit, so the view
  returned by the service would carry the old version and the next save would look stale.) A name
  refresh (`refreshRecipeNames`) does not touch the version.
- Aggregates that users edit concurrently (`meal`, `meal_slot`, `plan_template`, `occasion`,
  `occasion_template`, `household`) carry a `version` column (`@Version`).
- Child rows of a template or menu (`plan_template_item`, `occasion_item`,
  `occasion_template_item`) carry `household_id` with composite foreign keys to their parent and to
  `meal`; the `meal` side has no `ON DELETE`, so a used meal cannot be deleted.
- `rating` (V10, D27) has a composite foreign key `(meal_id, household_id)` to `meal` (no
  `ON DELETE`) and deliberately **no foreign key to `meal_slot`**: a rating outlives its slot, so it
  copies the slot's date, type and meal. `(slot_id, user_id)` is unique; a second writer loses the
  insert, so write it in its own transaction and retry (`feedback.internal.RatingWriter`), because a
  failed statement aborts a Postgres transaction.
- The plan is stored **per date** (`meal_slot.date`); a week is a query over seven dates.
- Timestamps: `timestamptz` / `Instant`; dates of the plan: `date` / `LocalDate`.
- Migrations must be compatible with the previous release (expand/contract), since Flyway
  runs at startup during a deploy (PLAN.md D13).
- Hikari: small pool, `minimumIdle: 0`, so idle connections don't keep Neon awake (D11).

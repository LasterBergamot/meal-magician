-- Recipe files from Google Drive on meals (#198, Phase 8): which Drive files a meal carries, and
-- which Drive folder a household connected as its recipe folder. Portable SQL: it runs unchanged on
-- H2 (PostgreSQL mode) and on Postgres. Both tables of the phase are here, so one migration touches
-- the schema.

-- Which Drive files a meal carries, in the order they were added. The file's name and type are a
-- copy, so the meal page needs no call to Drive; the "refresh names" pass keeps the name current.
-- household_id is stored too and the composite foreign key requires the meal to belong to that same
-- household, so the database refuses a link across households (persistence.md: join tables carry
-- the tenant). The primary key lets one file sit on several meals, but only once on each.
CREATE TABLE meal_recipe (
    meal_id      BIGINT       NOT NULL,
    household_id BIGINT       NOT NULL REFERENCES household (id) ON DELETE CASCADE,
    -- A Drive file id; the application accepts only [A-Za-z0-9_-]{10,128}.
    file_id      VARCHAR(128) NOT NULL,
    name         VARCHAR(300) NOT NULL,
    mime_type    VARCHAR(150) NOT NULL,
    -- 0, 1, 2 ... within the meal; the display order.
    position     INT          NOT NULL,
    CONSTRAINT pk_meal_recipe PRIMARY KEY (meal_id, file_id),
    CONSTRAINT fk_meal_recipe_meal FOREIGN KEY (meal_id, household_id)
        REFERENCES meal (id, household_id) ON DELETE CASCADE
);
-- "Which meals use this file?" (the recipe overview) and the tenant check on every join.
CREATE INDEX ix_meal_recipe_household_file ON meal_recipe (household_id, file_id);

-- The one Drive folder a household connected for its recipes (#199). One row per household. The
-- folder id is unique across households: the same folder cannot be connected to two households.
-- No entity maps this table before #199, which is fine: Hibernate validates only mapped tables.
CREATE TABLE recipe_folder (
    household_id BIGINT                   PRIMARY KEY REFERENCES household (id) ON DELETE CASCADE,
    folder_id    VARCHAR(128)             NOT NULL,
    name         VARCHAR(300)             NOT NULL,
    -- Who connected it; kept as a null if that person's account is deleted.
    connected_by BIGINT                   REFERENCES app_user (id) ON DELETE SET NULL,
    connected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_recipe_folder_folder UNIQUE (folder_id)
);

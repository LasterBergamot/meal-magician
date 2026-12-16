-- Drops the old web link of a meal (#206). Recipes are files in the household's Google Drive folder
-- since V16 (D34), and no release since v1.0.29 reads or writes this column (#205).
--
-- It is a migration of its own, at least one release after the code stopped using the column,
-- because the previous release still serves requests while a new one starts (D13). This deletes
-- data: going back needs a copy of the database, and a release older than v1.0.29 no longer runs.
ALTER TABLE meal DROP COLUMN recipe_url;

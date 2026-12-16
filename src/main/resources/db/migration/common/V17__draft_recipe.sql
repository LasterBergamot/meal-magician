-- A draft idea can come from a recipe file that has no meal yet (#229). The meal is made, with this
-- file linked, only when a member adds the idea or accepts the draft.
--
-- NULL for a library meal and for an idea the model made up. There is deliberately no check that
-- ties it to idea_name: the previous release does not know the column and leaves it set when it
-- turns an idea into a meal, which must keep working during a deploy or after a rollback (D13).
-- The file id is a Drive id ([A-Za-z0-9_-]{10,128}), never shown to the model.
ALTER TABLE assistant_draft_item ADD COLUMN idea_recipe_file_id VARCHAR(128);

# UI review

Read by the `ui-reviewer` agent (from `ai-common`). The agent holds the checks; this file holds the
values for Meal Magician.

- **Screenshots:** some browser tests save them to `build/e2e-screenshots/` (`task test-e2e`). They
  cover only a few pages so far; #253 adds more and uploads them from CI. For other pages run
  `task serve` and take them by hand.
- **File names:** `<page>-<phone|desktop>-<light|dark>.png`.
- **Widths:** 390 and 1280 px. **Themes:** light and dark. **Languages:** Hungarian (the default)
  and English.
- **Design rules:** `plan-ui-redesign.md` (tokens, components, shell) and `.claude/rules/web-ui.md`.

## Pages

| Page | States to show |
|------|----------------|
| Plan (`/plan`) | empty week, full week, a week with an occasion |
| Meals (`/meals`), one meal, the meal form | empty library, long names, many tags, a recipe linked |
| Occasions and occasion menus | none, upcoming and past ones |
| Wizard (`/assistant`) | empty chat, a conversation, an error, the monthly cap reached |
| Household, members, invitations | one member, several members, a pending invitation |
| Shared page (public link) | valid and expired link |

## Known and accepted

- Nothing yet.

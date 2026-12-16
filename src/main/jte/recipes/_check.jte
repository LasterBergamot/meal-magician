@import java.util.List
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param List<String> missing
@param boolean unchecked
<%-- The answer of GET /recipes/check?meal=<id>, loaded by htmx after the meal page. It holds only
     out-of-band swaps (hx-swap-oob="true") that replace the empty placeholders of meal/_recipes:
     recipe-state-<file id> gets a "not found in the folder" badge for each file that is really gone,
     and recipes-note gets one quiet line when some file could not be checked (Drive did not answer,
     or the list is not trustworthy yet). A file that could not be checked is never flagged. When
     every file is fine the response is empty. The placeholders' ids and classes are repeated here,
     because the swap replaces the whole element. --%>
@for(String id : missing)
  <span id="recipe-state-${id}" hx-swap-oob="true" class="empty:hidden">
    @template.ui._badge(tone = "warning", label = ctx.t("meal.detail.recipes.missing"), icon = IconName.ALERT)
  </span>
@endfor
@if(unchecked)
  <p id="recipes-note" hx-swap-oob="true" role="status" class="text-sm text-ink-muted empty:hidden">${ctx.t("meal.detail.recipes.unchecked")}</p>
@endif

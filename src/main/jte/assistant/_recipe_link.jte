@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param String name
@param String href
<%-- "Open the recipe" of a suggested recipe file (#229), so a member can read it before saying yes.
     It opens Google Drive in a new tab; the server builds the address from the file id. --%>
<a href="${href}" target="_blank" rel="noopener noreferrer" class="inline-flex min-h-11 items-center gap-1.5 self-start text-sm font-bold text-brand underline hover:text-brand-hover">
  @template.ui._icon(name = IconName.BOOK, size = 16, filled = false)
  <span>${ctx.t("assistant.recipe.open")}<span class="sr-only">: ${name} ${ctx.t("recipes.page.newtab")}</span></span>
</a>

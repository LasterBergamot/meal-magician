@import java.util.List
@import hu.lasterbergamot.mealmagician.catalog.RecipeFile
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param List<RecipeFile> recipes
@param long mealId
@param String mealName
<%-- The book icon that opens a meal's recipe, drawn beside the meal's own link (the planned meal on
     the week, the menu line on an occasion). One file opens in a new tab at the file's Drive link
     (RecipeFile.href() builds it, so the page only ever links to drive.google.com); several files open
     the meal's page at its recipes (#recipes). With no file nothing is drawn. The accessible name
     carries the meal's name. It is a sibling of the meal's link, never inside it, because a link may
     not contain another link. 44 px square, the touch minimum. --%>
@if(!recipes.isEmpty())
  @if(recipes.size() == 1)
    <a href="${recipes.get(0).href()}" target="_blank" rel="noopener noreferrer"
       class="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-sm border-2 border-outline bg-surface-raised text-ink shadow-sticker-1 hover:bg-surface-sunken active:translate-x-px active:translate-y-0.5 active:shadow-none">
      @template.ui._icon(name = IconName.BOOK, size = 22, filled = false)
      <span class="sr-only">${ctx.t("meal.recipes.open", mealName)}</span>
    </a>
  @else
    <a href="/meals/${mealId}#recipes"
       class="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-sm border-2 border-outline bg-surface-raised text-ink shadow-sticker-1 hover:bg-surface-sunken active:translate-x-px active:translate-y-0.5 active:shadow-none">
      @template.ui._icon(name = IconName.BOOK, size = 22, filled = false)
      <span class="sr-only">${ctx.t("meal.recipes.openSeveral", mealName)}</span>
    </a>
  @endif
@endif

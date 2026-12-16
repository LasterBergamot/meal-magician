@import java.util.Map
@import hu.lasterbergamot.mealmagician.catalog.MealView
@import hu.lasterbergamot.mealmagician.catalog.RecipeFile
@import hu.lasterbergamot.mealmagician.catalog.internal.RecipeIcons
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param MealView meal
@param String errorKey
@param boolean conflict
<%-- The recipe card of the meal page (#203): the files linked to the meal, each with a type icon, its
     name as a link that opens the file in Drive in a new tab (RecipeFile.href() builds the address,
     so the page only ever links to drive.google.com), a place for the "not found in the folder"
     badge and a remove button behind a confirm. Below the list, "Add recipe" opens a sheet with the
     same search as the meal form; choosing a file links it at once.

     The whole section is what htmx swaps (outerHTML, #recipes): POST /meals/{id}/recipes and
     .../remove answer with this fragment, so the open sheet and the confirm dialogs are replaced
     with it, which closes them. errorKey is the message key of a refused add (422), or null;
     conflict adds the "someone else changed this meal" warning (409).

     With the recipes feature off (ctx.recipes() false) the list stays readable but there is no add
     button, no remove button and no check. With it on, a hidden loader asks GET /recipes/check after
     the page has loaded; its answer fills the empty recipe-state-<file id> and recipes-note
     placeholders below out of band, so a slow Drive never delays the page. The section has
     id="recipes" because the book icon of a meal with several files links to /meals/{id}#recipes;
     scroll-mt keeps the heading below the phone's sticky top bar. --%>
<section id="recipes" aria-labelledby="recipes-heading" hx-target="#recipes" hx-swap="outerHTML" class="flex scroll-mt-20 flex-col gap-3">
  <h2 id="recipes-heading" class="font-display text-xl font-semibold text-ink">${ctx.t("meal.detail.recipes.heading")}</h2>

  @if(conflict)
    @template.ui._alert(kind = "warning", title = ctx.t("meal.conflict.title"), message = ctx.t("meal.detail.recipes.conflict"), action = @`
      @template.meal._link_button(variant = "secondary", href = "/meals/" + meal.id(), label = ctx.t("meal.conflict.reload"), icon = null)
    `)
  @endif
  @if(errorKey != null)
    @template.ui._alert(kind = "danger", title = ctx.t("meal.detail.recipes.error"), message = ctx.t(errorKey), action = null)
  @endif

  @if(meal.recipes().isEmpty())
    <p class="text-ink-muted">${ctx.t("meal.detail.recipes.empty")}</p>
  @else
    <ul aria-label="${ctx.t("meal.detail.recipes.list")}" class="flex flex-col gap-2">
      @for(RecipeFile file : meal.recipes())
        <li class="flex items-center gap-3 rounded-md border-2 border-outline bg-surface-raised pl-3">
          <span class="shrink-0 text-ink-muted">
            @template.ui._icon(name = RecipeIcons.of(file.kind()), size = 22, filled = false)
          </span>
          <div class="flex min-w-0 flex-1 flex-wrap items-center gap-x-3 gap-y-1">
            <a href="${file.href()}" target="_blank" rel="noopener noreferrer" class="flex min-h-11 min-w-0 items-center break-words font-bold text-brand underline hover:text-brand-hover">${file.name()}<span class="sr-only"> (${ctx.t("meal.detail.recipes.newtab")})</span></a>
            <span id="recipe-state-${file.fileId()}" class="empty:hidden"></span>
          </div>
          @if(ctx.recipes())
            @template.ui._confirm(id = "remove-recipe-" + file.fileId(), title = ctx.t("meal.detail.recipes.remove.title", file.name()), message = ctx.t("meal.detail.recipes.remove.message"),
              cancelLabel = ctx.t("confirm.cancel"), confirmLabel = ctx.t("meal.detail.recipes.remove.submit"),
              attrs = Map.of("hx-post", "/meals/" + meal.id() + "/recipes/" + file.fileId() + "/remove"),
              trigger = @`@template.ui._button(variant = "ghost", size = "icon", type = "button", label = ctx.t("meal.detail.recipes.remove", file.name()), icon = IconName.TRASH, busy = false, disabled = false, attrs = Map.of("x-on:click", "show"))`)
          @endif
        </li>
      @endfor
    </ul>
  @endif

  <p id="recipes-note" class="text-sm text-ink-muted empty:hidden"></p>

  @if(ctx.recipes())
    @if(meal.recipes().size() >= RecipeFile.MAX_PER_MEAL)
      <p class="text-sm text-ink-muted">${ctx.t("meal.error.recipes.limit")}</p>
    @else
      <div>
        @template.meal._recipe_sheet(ctx = ctx, meal = meal)
      </div>
    @endif
    @if(!meal.recipes().isEmpty())
      <div hidden hx-get="/recipes/check?meal=${meal.id()}" hx-trigger="load" hx-swap="none"></div>
    @endif
  @endif
</section>

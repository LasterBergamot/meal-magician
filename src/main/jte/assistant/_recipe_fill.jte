@import java.util.Map
@import hu.lasterbergamot.mealmagician.assistant.internal.RecipeFillPage
@import hu.lasterbergamot.mealmagician.catalog.RecipeFile
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param RecipeFillPage page
<%-- "Fill in from the recipe" on the meal form (#231). The form loads it into #recipe-fill-slot and
     every answer replaces it. It sits INSIDE the meal form, so its buttons are type="button" and
     send only the linked files and the choice (hx-params), never the rest of the form, and an error
     has no "Try again" submit button: that would save the meal.
     It shows only while the form has a recipe chip (the group-has class; the form is the group).
     A proposal's names carry data-for (the id of the field they belong to) and data-value. The
     Alpine component "recipeFill" hands them to the fields, which add what they do not have yet.
     Names come from the model and the file name from Drive: escaped like any user text. --%>
<div id="recipe-fill" x-data="recipeFill" class="hidden flex-col gap-3 group-has-[[data-chip]_input[name=recipes]]/meal:flex">
  <div class="flex flex-col items-start gap-1.5">
    @template.ui._button(variant = "secondary", size = "md", type = "button", label = ctx.t("assistant.fill.button"), icon = IconName.WAND, busy = false, disabled = false,
      attrs = Map.of("id", "recipe-fill-button", "hx-post", "/assistant/recipes/read", "hx-target", "#recipe-fill", "hx-swap", "outerHTML", "hx-params", "recipes", "aria-describedby", "recipe-fill-note"))
    <p id="recipe-fill-note" class="text-sm text-ink-muted">${ctx.t("assistant.fill.note")}</p>
  </div>
  <div role="status" class="contents">
    @if(page.notice() != null)
      @template.assistant._error(ctx = ctx, notice = page.notice())
    @elseif(!page.choices().isEmpty())
      <p class="font-bold text-ink">${ctx.t("assistant.fill.choose")}</p>
      <ul class="flex flex-col gap-2">
        @for(RecipeFile file : page.choices())
          <li>
            <button type="button" name="file" value="${file.fileId()}" hx-post="/assistant/recipes/read" hx-target="#recipe-fill" hx-swap="outerHTML" hx-params="file"
                    class="flex min-h-11 w-full items-center gap-3 rounded-md border-2 border-outline bg-surface-raised px-4 py-2 text-left font-extrabold text-ink shadow-sticker-1 hover:bg-brand-soft hover:text-brand-ink">
              @template.ui._icon(name = IconName.BOOK, size = 20, filled = false)
              <span class="min-w-0 break-words">${file.name()}</span>
            </button>
          </li>
        @endfor
      </ul>
    @elseif(page.proposal() != null && page.proposal().isEmpty())
      @template.ui._alert(kind = "info", title = ctx.t("assistant.fill.nothing.title"), message = ctx.t("assistant.fill.nothing", page.proposal().recipeName()), action = null)
    @elseif(page.proposal() != null)
      <div id="recipe-fill-result" class="flex flex-col gap-2 rounded-lg border-2 border-dashed border-outline bg-surface-raised p-4">
        <p class="break-words font-extrabold text-ink">${ctx.t("assistant.fill.title", page.proposal().recipeName())}</p>
        @if(!page.proposal().ingredients().isEmpty())
          <p class="text-sm font-bold text-ink">${ctx.t("assistant.fill.ingredients")}</p>
          <ul class="flex flex-wrap gap-x-3 gap-y-1 text-sm text-ink">
            @for(String ingredient : page.proposal().ingredients())
              <li data-for="meal-ingredients" data-value="${ingredient}" class="break-words">${ingredient}</li>
            @endfor
          </ul>
        @endif
        @if(!page.proposal().tags().isEmpty())
          <p class="text-sm font-bold text-ink">${ctx.t("assistant.fill.tags")}</p>
          <ul class="flex flex-wrap gap-x-3 gap-y-1 text-sm text-ink">
            @for(String tag : page.proposal().tags())
              <li data-for="meal-tags" data-value="${tag}" class="break-words">${tag}</li>
            @endfor
          </ul>
        @endif
        <p class="text-sm text-ink-muted">${ctx.t("assistant.fill.check")}</p>
      </div>
    @endif
  </div>
</div>

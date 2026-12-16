@import java.util.Map
@import hu.lasterbergamot.mealmagician.recipes.internal.RecipeRow
@import hu.lasterbergamot.mealmagician.recipes.internal.RecipesPage
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param RecipesPage page
<%-- The part of the recipes page that changes while searching: notices, the "Not linked yet" chip and
     the files (or an empty state). htmx swaps it into #recipes-results; the page and this fragment are
     the same markup, so a reload shows what the swap showed. The hidden input in #recipes-state carries
     the switch that the search box does not hold itself, which the search box includes in its request. --%>
<div id="recipes-state" hidden>
  @if(page.filter().unlinked())
    <input type="hidden" name="unlinked" value="true">
  @endif
</div>

@if(page.unavailable())
  @template.ui._alert(kind = "danger", title = ctx.t("recipes.page.unavailable.title"), message = ctx.t("recipes.page.unavailable.message"), action = null)
@else
  @if(page.stale())
    @template.ui._alert(kind = "warning", title = ctx.t("recipes.page.stale.title"), message = ctx.t("recipes.page.stale.message"), action = null)
  @endif
  @if(page.textSearchFailed())
    @template.ui._alert(kind = "warning", title = ctx.t("recipes.page.textfailed.title"), message = ctx.t("recipes.page.textfailed.message"), action = null)
  @endif
  @if(page.truncated())
    @template.ui._alert(kind = "info", title = ctx.t("recipes.page.truncated.title"), message = ctx.t("recipes.page.truncated.message"), action = null)
  @endif
  @if(page.showSearch())
    <div class="flex flex-wrap gap-2">
      @template.ui._chip(label = ctx.t("recipes.page.filter.unlinked"), selected = page.filter().unlinked(),
        attrs = Map.of("hx-get", page.filter().hrefToggleUnlinked(), "hx-target", "#recipes-results", "hx-push-url", "true"))
    </div>
  @endif
  @if(page.rows().isEmpty())
    @if(!page.connected() && page.owner())
      @template.ui._empty(icon = IconName.HOME, heading = ctx.t(page.emptyKey() + ".heading"), message = ctx.t(page.emptyKey() + ".message"), action = @`
        @template.meal._link_button(variant = "primary", href = "/households", label = ctx.t("recipes.page.empty.nofolder.action"), icon = IconName.HOME)
      `)
    @elseif(page.connected() && page.filter().active())
      @template.ui._empty(icon = IconName.SEARCH, heading = ctx.t(page.emptyKey() + ".heading"), message = ctx.t(page.emptyKey() + ".message"), action = @`
        @template.meal._link_button(variant = "secondary", href = page.filter().hrefClear(), label = ctx.t("recipes.page.empty.clear"), icon = IconName.X)
      `)
    @else
      @template.ui._empty(icon = page.connected() ? IconName.BOOK : IconName.HOME, heading = ctx.t(page.emptyKey() + ".heading"), message = ctx.t(page.emptyKey() + ".message"), action = null)
    @endif
  @else
    <ul class="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
      @for(RecipeRow row : page.rows())
        @template.recipes._row(ctx = ctx, row = row)
      @endfor
    </ul>
  @endif
@endif

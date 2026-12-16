@import java.util.Map
@import hu.lasterbergamot.mealmagician.recipes.internal.RecipesPage
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param RecipesPage page
<%-- The recipes page (#204): the files of the household's connected Drive folder and the meals that
     use them. It mirrors the meal library: the search box sits in a GET form (Enter works without
     htmx), its hx-* attributes swap only #recipes-results while typing, and the same URL answers an
     htmx request with _list only. The page is not a navigation destination: the Meals tab stays
     lit and the Meals | Recipes switch moves between the two. --%>
@template.layout.base(ctx = ctx, title = ctx.t("recipes.page.title"), content = @`
  <section class="flex flex-col gap-6">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h1 class="font-display text-3xl font-semibold text-ink">${ctx.t("recipes.page.heading")}</h1>
      @template.recipes._switch(ctx = ctx, recipes = true)
    </div>

    <form method="get" action="/recipes" class="flex flex-col gap-4">
      @if(page.showSearch())
        @template.ui._search(id = "recipes-q", name = "q", label = ctx.t("recipes.page.search.label"), value = page.filter().q(), placeholder = ctx.t("recipes.page.search.placeholder"), disabled = false,
          attrs = Map.of("hx-get", "/recipes", "hx-trigger", "input changed delay:300ms, search", "hx-target", "#recipes-results", "hx-include", "#recipes-state", "hx-push-url", "true", "hx-sync", "this:replace"))
      @endif
      <div id="recipes-results" class="flex flex-col gap-4">
        @template.recipes._list(ctx = ctx, page = page)
      </div>
    </form>
  </section>
`)

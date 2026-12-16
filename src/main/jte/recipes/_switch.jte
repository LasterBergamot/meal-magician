@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param boolean recipes
<%-- The Meals | Recipes switch at the top of the Meals page and of the Recipes page (shown only
     while the recipes feature is on). It looks like ui/_segmented, but the two segments change
     pages, so they are plain links with aria-current="page", inside a nav, not a tablist. recipes
     is true on the Recipes page. Each link is 44 px tall. --%>
<nav aria-label="${ctx.t("recipes.page.switch.label")}"
     class="inline-flex max-w-full gap-1 rounded-full border-2 border-border-strong bg-surface-sunken p-1">
  @if(recipes)
    <a href="/meals" class="inline-flex min-h-11 items-center gap-1.5 rounded-full border-2 border-transparent px-4 text-sm font-extrabold text-ink hover:bg-surface-raised">
      <span>${ctx.t("recipes.page.switch.meals")}</span>
    </a>
    <a href="/recipes" aria-current="page" class="inline-flex min-h-11 items-center gap-1.5 rounded-full border-2 border-outline bg-brand px-4 text-sm font-extrabold text-on-brand shadow-sticker-1">
      @template.ui._icon(name = IconName.CHECK, size = 20, filled = false)
      <span>${ctx.t("recipes.page.switch.recipes")}</span>
    </a>
  @else
    <a href="/meals" aria-current="page" class="inline-flex min-h-11 items-center gap-1.5 rounded-full border-2 border-outline bg-brand px-4 text-sm font-extrabold text-on-brand shadow-sticker-1">
      @template.ui._icon(name = IconName.CHECK, size = 20, filled = false)
      <span>${ctx.t("recipes.page.switch.meals")}</span>
    </a>
    <a href="/recipes" class="inline-flex min-h-11 items-center gap-1.5 rounded-full border-2 border-transparent px-4 text-sm font-extrabold text-ink hover:bg-surface-raised">
      <span>${ctx.t("recipes.page.switch.recipes")}</span>
    </a>
  @endif
</nav>

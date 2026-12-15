@import hu.lasterbergamot.mealmagician.catalog.RecipeUse
@import hu.lasterbergamot.mealmagician.recipes.internal.RecipeRow
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param RecipeRow row
<%-- One recipe file: the icon of its kind, its name (a link that opens the file in Drive in a new
     tab; the address is built by RecipeFile.href(), so it always points at drive.google.com), the
     folder it sits in, a hint when it was found by its text, and the meals that use it (links to
     their pages, archived ones marked) or a badge saying that none does. "Make a meal" opens the
     new-meal form with the file linked. The name wraps instead of being cut, and both controls are
     at least 44 px tall. --%>
<li>
  @template.ui._card(variant = "default", content = @`
    <div class="flex items-start gap-3">
      <span class="mt-0.5 flex size-10 shrink-0 items-center justify-center rounded-full border-2 border-outline bg-accent-soft text-accent-ink">
        @template.ui._icon(name = row.icon(), size = 22, filled = false)
      </span>
      <div class="flex min-w-0 flex-1 flex-col gap-1">
        <h2 class="min-w-0 break-words font-display text-xl font-semibold leading-7 text-ink">
          <a href="${row.file().href()}" target="_blank" rel="noopener noreferrer" class="inline-flex min-h-11 items-center underline decoration-2 underline-offset-4 hover:text-brand">${row.file().name()}<span class="sr-only">${ctx.t("recipes.page.newtab")}</span></a>
        </h2>
        @if(!row.hit().folderPath().isEmpty())
          <p class="break-words text-sm text-ink-muted">${row.hit().folderPath()}</p>
        @endif
        @if(row.hit().byText())
          <p class="text-sm font-bold text-ink-muted">${ctx.t("recipes.page.bytext")}</p>
        @endif
      </div>
    </div>
    @if(row.linked())
      <div class="flex flex-col gap-1">
        <p class="text-sm font-bold text-ink-muted">${ctx.t("recipes.page.usedby")}</p>
        <ul class="flex flex-wrap gap-x-4">
          @for(RecipeUse use : row.uses())
            <li><a href="/meals/${use.mealId()}" class="inline-flex min-h-11 items-center text-base font-bold text-brand underline underline-offset-4 hover:text-brand-ink">${use.mealName()}@if(use.archived()) <span class="ml-1 text-sm font-medium text-ink-muted">(${ctx.t("recipes.page.archived")})</span>@endif</a></li>
          @endfor
        </ul>
      </div>
    @else
      <div>@template.ui._badge(tone = "accent", label = ctx.t("recipes.page.unlinked"), icon = null)</div>
    @endif
    <div>
      <a href="${row.makeMealHref()}" aria-label="${ctx.t("recipes.page.make.for", row.file().name())}"
         class="inline-flex min-h-11 items-center justify-center gap-2 whitespace-nowrap rounded-md border-2 border-outline bg-surface-raised px-4 font-sans text-sm font-extrabold leading-5 text-ink shadow-sticker-1 hover:-translate-x-px hover:-translate-y-px hover:bg-surface-sunken hover:shadow-sticker-2 active:translate-x-px active:translate-y-0.5 active:shadow-none">
        @template.ui._icon(name = IconName.PLUS, size = 20, filled = false)
        <span>${ctx.t("recipes.page.make")}</span>
      </a>
    </div>
  `)
</li>

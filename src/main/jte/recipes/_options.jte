@import hu.lasterbergamot.mealmagician.recipes.RecipeHit
@import hu.lasterbergamot.mealmagician.recipes.internal.RecipeOptions
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param RecipeOptions options
<%-- The rows of the recipe picker's list (GET /recipes/options?q=&name=). htmx puts them inside the
     <ul role="listbox"> of a combobox, so this fragment is only <li> rows: the matching files of the
     household's own recipe folder (best match first), then at most one notice row (no folder, Drive
     not answering, nothing found, or the search inside the files failed). A row carries the file id
     in data-value and the name in data-label; the combobox script reads both when a row is clicked or
     chosen with the keyboard. The folder path and the "in the text" hint are part of the row's text
     but not of data-label. A row is at least 44 px tall (the touch minimum). --%>
@for(RecipeHit hit : options.hits())
  <li role="option" aria-selected="false" data-value="${hit.file().fileId()}" data-label="${hit.file().name()}"
      class="flex min-h-11 cursor-pointer flex-col justify-center px-4 py-2 text-base text-ink hover:bg-surface-sunken aria-selected:bg-brand-soft aria-selected:text-brand-ink">
    <span class="min-w-0 break-words">${hit.file().name()}</span>
    @if(!hit.folderPath().isEmpty() || hit.byText())
      <span class="flex min-w-0 flex-wrap items-center gap-x-2 text-sm text-ink-muted">
        @if(!hit.folderPath().isEmpty())
          <span class="min-w-0 break-words">${hit.folderPath()}</span>
        @endif
        @if(hit.byText())
          <span class="font-bold">${ctx.t("recipes.options.bytext")}</span>
        @endif
      </span>
    @endif
  </li>
@endfor
@if(options.noticeKey() != null)
  <li role="presentation" class="px-4 py-3 text-sm text-ink-muted">${ctx.t(options.noticeKey())}</li>
@endif

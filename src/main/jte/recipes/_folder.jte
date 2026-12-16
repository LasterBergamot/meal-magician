@import java.util.Map
@import hu.lasterbergamot.mealmagician.recipes.internal.RecipeFolderPage
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param RecipeFolderPage folder
<%-- The owner's recipe folder card on the households page (#202). The page loads it with hx-get on
     load; every action answers with this whole section again (#recipe-folder), so the card swaps itself.
     Not connected: three steps, the service account's address with a Copy button (clipboard) and the link
     field. Connected: the folder's name, the file count, the time of the last read, a warning when the
     list is cut or Drive is not reachable, Refresh, and Disconnect behind a ui/_confirm. A refused link
     comes back with 422 and its message under the field. The form has novalidate: the server judges the
     link, so a long Drive link is never stopped by the browser. The dialog sits inside the card, and the
     disconnect response replaces the card, which closes it. --%>
<section id="recipe-folder">
  @template.ui._card(variant = "default", content = @`
    <h2 class="font-display text-[22px] font-semibold leading-7 text-ink">${ctx.t("recipes.folder.heading")}</h2>
    <p class="text-ink-muted">${ctx.t("recipes.folder.intro")}</p>
    @if(folder.status().connected())
      <div class="flex flex-col gap-3">
        <div>
          @template.ui._badge(tone = "success", label = ctx.t("recipes.folder.connected"), icon = IconName.CHECK)
        </div>
        <p class="break-words font-sans text-lg font-extrabold leading-6 text-ink">${folder.status().folderName()}</p>
        <p class="text-ink-muted">${ctx.t("recipes.folder.files", folder.status().fileCount())}</p>
        @if(folder.checked() != null)
          <p class="text-sm text-ink-muted">${ctx.t("recipes.folder.checked", folder.checked())}</p>
        @endif
        @if(folder.status().truncated())
          @template.ui._alert(kind = "warning", title = ctx.t("recipes.folder.truncated"), message = ctx.t("recipes.folder.truncated.hint"), action = null)
        @endif
        @if(!folder.status().available())
          @template.ui._alert(kind = "warning", title = ctx.t("recipes.folder.unavailable"), message = ctx.t("recipes.folder.unavailable.hint"), action = null)
        @endif
        <div class="flex flex-wrap items-center gap-3">
          @template.ui._button(variant = "secondary", size = "md", type = "button", label = ctx.t("recipes.folder.refresh"), icon = null, busy = false, disabled = false, attrs = Map.of("hx-post", "/recipes/folder/refresh", "hx-target", "#recipe-folder", "hx-swap", "outerHTML"))
          @template.ui._confirm(id = "recipe-folder-disconnect", title = ctx.t("recipes.folder.disconnect.title"), message = ctx.t("recipes.folder.disconnect.message"), cancelLabel = ctx.t("confirm.cancel"), confirmLabel = ctx.t("recipes.folder.disconnect"),
            attrs = Map.of("hx-post", "/recipes/folder/disconnect", "hx-target", "#recipe-folder", "hx-swap", "outerHTML"),
            trigger = @`@template.ui._button(variant = "danger", size = "md", type = "button", label = ctx.t("recipes.folder.disconnect"), icon = IconName.TRASH, busy = false, disabled = false, attrs = Map.of("x-on:click", "show"))`)
        </div>
      </div>
    @else
      <ol class="flex list-decimal flex-col gap-2 pl-5 text-ink">
        <li>${ctx.t("recipes.folder.step.share")}</li>
        <li>${ctx.t("recipes.folder.step.copy")}</li>
        <li>${ctx.t("recipes.folder.step.paste")}</li>
      </ol>
      @if(folder.status().account() != null && !folder.status().account().isBlank())
        <div x-data="clipboard" class="flex flex-col gap-2">
          <label for="recipe-folder-account" class="text-sm font-extrabold leading-5 text-ink">${ctx.t("recipes.folder.account")}</label>
          <input id="recipe-folder-account" x-ref="field" type="text" readonly value="${folder.status().account()}"
                 class="block h-12 w-full rounded-md border-2 border-border-strong bg-surface-raised px-4 font-mono text-sm text-ink">
          <div class="flex flex-wrap items-center gap-3">
            @template.ui._button(variant = "secondary", size = "md", type = "button", label = ctx.t("recipes.folder.copy"), icon = IconName.COPY, busy = false, disabled = false, attrs = Map.of("x-on:click", "copy"))
            <p x-ref="status" x-text="message" data-copied="${ctx.t("recipes.folder.copied")}" role="status" class="text-sm font-bold"></p>
          </div>
        </div>
      @endif
      <form class="flex flex-col gap-4" hx-post="/recipes/folder" hx-target="#recipe-folder" hx-swap="outerHTML" novalidate>
        @template.ui._field(id = "recipe-folder-link", name = "link", label = ctx.t("recipes.folder.link"), type = "url", value = folder.link(), hint = null, error = folder.error() == null ? null : ctx.t(folder.error()), required = true, disabled = false, attrs = Map.of("autocomplete", "off", "spellcheck", "false"))
        <div>
          @template.ui._button(variant = "primary", size = "md", type = "submit", label = ctx.t("recipes.folder.connect"), icon = null, busy = false, disabled = false, attrs = Map.of())
        </div>
      </form>
    @endif
    <p class="text-sm text-ink-muted">${ctx.t("recipes.folder.privacy")}</p>
  `)
</section>

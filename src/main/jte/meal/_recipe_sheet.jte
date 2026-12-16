@import java.util.Map
@import hu.lasterbergamot.mealmagician.catalog.MealView
@import hu.lasterbergamot.mealmagician.shared.web.IconName
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param MealView meal
<%-- The "Add recipe" button of the meal page and its sheet (#203). Opening the sheet also loads the
     list: the button is both the sheet's trigger (x-on:click="show") and an htmx request for
     /recipes/options with the meal's name, so files that look like the meal are suggested before
     anything is typed. The search field refetches the list as the person types.

     The sheet's content is the same combobox component as the meal form's recipe picker (x-data
     "combobox", app.js), in two modes set on the form: data-strict (only a listed row can be
     chosen) and data-submit (choosing a row posts this form at once, with the file id in the hidden
     "file" input, instead of adding a chip). It keeps the pattern's keyboard handling and
     screen-reader wiring: the search input is role="combobox" and the rows are role="option" in a
     listbox that is always shown. The browser posts the file id only; the server looks the file up
     in the household's recipe folder. The sheet sits inside meal/_recipes, so the answer to the
     post replaces it. --%>
@template.ui._sheet(id = "recipe-sheet", title = ctx.t("meal.detail.recipes.sheet"), closeLabel = ctx.t("sheet.close"), role = "dialog", centred = false, closable = true,
  trigger = @`@template.ui._button(variant = "secondary", size = "md", type = "button", label = ctx.t("meal.detail.recipes.add"), icon = IconName.PLUS, busy = false, disabled = false,
    attrs = Map.of("x-on:click", "show", "hx-get", "/recipes/options", "hx-target", "#recipe-sheet-listbox", "hx-swap", "innerHTML", "hx-include", "#recipe-sheet-name, #recipe-sheet-q"))`,
  body = @`
    <form method="post" action="/meals/${meal.id()}/recipes" hx-post="/meals/${meal.id()}/recipes" x-data="combobox" data-strict="true" data-submit class="flex flex-col gap-3">
      @if(ctx.csrf() != null)
        <input type="hidden" name="_csrf" value="${ctx.csrf().token()}">
      @endif
      <input type="hidden" name="file" x-ref="file">
      <input type="hidden" id="recipe-sheet-name" name="name" value="${meal.name()}">
      @template.ui._search(id = "recipe-sheet-q", name = "q", label = ctx.t("meal.detail.recipes.search.label"), value = "", placeholder = ctx.t("meal.detail.recipes.search.placeholder"), disabled = false,
        attrs = Map.ofEntries(
          Map.entry("hx-get", "/recipes/options"), Map.entry("hx-trigger", "input changed delay:300ms, search"), Map.entry("hx-target", "#recipe-sheet-listbox"), Map.entry("hx-swap", "innerHTML"),
          Map.entry("hx-include", "this, #recipe-sheet-name"), Map.entry("hx-sync", "this:replace"),
          Map.entry("role", "combobox"), Map.entry("aria-controls", "recipe-sheet-listbox"), Map.entry("aria-expanded", "true"), Map.entry("aria-autocomplete", "list"),
          Map.entry("x-ref", "input"), Map.entry("x-on:keydown", "onKeydown"), Map.entry("x-on:input", "typed")))
      <ul id="recipe-sheet-listbox" x-ref="listbox" role="listbox" aria-label="${ctx.t("meal.detail.recipes.search.list")}" x-on:click="choose" x-on:mousedown="keepFocus"
          class="flex flex-col divide-y-2 divide-border overflow-hidden rounded-md border-2 border-outline bg-surface-raised not-has-[li]:hidden"></ul>
    </form>
  `)

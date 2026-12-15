@import java.util.List
@import java.util.Map
@import hu.lasterbergamot.mealmagician.shared.i18n.Messages

@param List<Messages> languages
<%-- The "starting up" page (#212). The service worker keeps one copy of it and shows it when the app
     does not answer because it is still waking up, so it must be the same for everybody: no person,
     no household, no CSRF token (that would start a session) and no cookie. It holds every language,
     the default one visible; static/js/starting.js picks the language and the theme in the browser.
     Not layout/base, which has all of the above. Rules as everywhere: no inline <script>, no
     onclick= handlers, no style= attributes, no literal text. After a change here, raise the cache
     name in sw.js, or browsers keep their old copy. --%>
<!DOCTYPE html>
<html lang="${languages.getFirst().language()}" data-theme="system" class="h-full">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <meta name="robots" content="noindex">
  <meta name="theme-color" media="(prefers-color-scheme: light)" content="#6d3fe0">
  <meta name="theme-color" media="(prefers-color-scheme: dark)" content="#130c2e">
  <title>${languages.getFirst().t("app.name")}</title>
  <link rel="icon" type="image/svg+xml" href="/icons/favicon.svg">
  <link rel="stylesheet" href="/css/app.css">
  <script src="/js/starting.js" defer></script>
</head>
<body class="flex min-h-full flex-col items-center justify-center px-4 py-6 text-ink antialiased">
  <main id="main" class="w-full max-w-md">
    @template.ui._card(variant = "default", content = @`
      @for(var text : languages)
        <section data-starting-language="${text.language()}" lang="${text.language()}" hidden="${text != languages.getFirst()}">
          <div class="flex flex-col items-center gap-4 py-2 text-center md:py-4">
            <img src="/icons/favicon.svg" alt="" width="80" height="80" class="size-20">
            <div data-starting-state="waiting" role="status" class="flex flex-col items-center gap-4 [&[hidden]]:hidden">
              <h1 class="font-display text-[30px] font-semibold leading-9 text-ink">${text.t("starting.title")}</h1>
              <p class="max-w-[46ch] text-base leading-6 text-ink-muted">${text.t("starting.message")}</p>
              <span aria-hidden="true" class="size-8 animate-spin rounded-full border-4 border-brand border-t-transparent motion-reduce:animate-none"></span>
            </div>
            <div data-starting-state="gave-up" role="alert" hidden class="flex flex-col items-center gap-4 [&[hidden]]:hidden">
              <h1 class="font-display text-[30px] font-semibold leading-9 text-ink">${text.t("starting.slow.title")}</h1>
              <p class="max-w-[46ch] text-base leading-6 text-ink-muted">${text.t("starting.slow.message")}</p>
              @template.ui._button(variant = "primary", size = "md", type = "button", label = text.t("starting.retry"), icon = null, busy = false, disabled = false, attrs = Map.of("data-starting-retry", ""))
            </div>
          </div>
        </section>
      @endfor
    `)
  </main>
</body>
</html>

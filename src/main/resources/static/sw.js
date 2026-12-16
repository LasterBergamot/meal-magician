// Service worker (PLAN.md D5). Its job is to make the app installable and to serve our own static
// files (CSS, JS, icons, manifest) quickly. It deliberately does NOT cache htmx fragments, pages or
// anything else with household data, and it provides no offline mode: when the network is down the
// browser's normal error page is the right answer.
//
// One page is kept, and it holds no data: the "starting up" page (#212). After a quiet period the
// app needs several seconds to start, and until then the browser would show nothing. When a page
// load gets no answer within PATIENCE_MS, or an error that Cloud Run sent because no instance was up
// yet, this worker shows that page. It waits for the app and then loads the wanted address again.
//
// Strategy "stale-while-revalidate": answer from the cache at once, refresh the cache in the
// background, so a changed file shows up on the next load. In development, hold Shift while
// reloading or tick "Disable cache" / "Update on reload" in the browser's dev tools.
// v2 (R1): the self-hosted fonts joined the cached paths. A new name makes the activate step drop
// the v1 cache, so nothing stale survives an update.
// v3 (#126): a new name drops the v2 cache. Public share pages (/share/..., D28) and every HTML
// response are deliberately never cached: STATIC_PATHS must stay an allowlist of static folders
// (PwaAssetsTest fails if it could match /share/).
// v4 (#130): the heading font changed to Baloo 2; a new name drops the v3 cache.
// v5 (#156): app.js gained the combobox component; a new name drops the v4 cache.
// v7 (#160): app.js gained the wizard's abort-on-close, assistant-close and focus handlers; a new
// name drops the v6 cache.
// v8 (#161): app.js gained the chat composer's counter and Ctrl/Cmd + Enter send; a new name drops
// the v7 cache.
// v9 (#212): the "starting up" page and the files it needs are fetched when the worker is installed.
// v10 (#203): app.js gave the combobox chips a label beside their value, a strict mode for recipe
// files and a submit mode for the "Add recipe" sheet; a new name drops the v9 cache.
const CACHE = 'mm-static-v10';
const STATIC_PATHS = /^\/(css|js|icons|fonts)\/|^\/manifest\.webmanifest$/;

const STARTING_PAGE = '/starting';
// Everything that page loads, the fonts included: a file that is missing here would be asked from the
// sleeping server.
const STARTING_FILES = [
  '/css/app.css',
  '/js/starting.js',
  '/icons/favicon.svg',
  '/fonts/baloo2-latin.woff2',
  '/fonts/nunito-latin.woff2',
];
const PATIENCE_MS = 2000;
// Cloud Run keeps an idle instance for some minutes, so after an answer the app counts as awake for
// this long and slow answers are left alone: they mean a slow connection, not a sleeping app.
const STAYS_AWAKE_MS = 5 * 60 * 1000;
// Never for these, whatever happens: the public share page (D28), the sign-in round trip (its
// addresses work only once) and everything that is not a page of the app.
const NEVER_STARTING = /^\/(share|oauth2|login\/oauth2|actuator|starting)(\/|$)/;

let awakeUntil = 0;

self.addEventListener('install', (event) => {
  self.skipWaiting();
  event.waitUntil(
    caches.open(CACHE).then((cache) =>
      cache.addAll([
        // Without cookies: the copy must be the same for everybody and start no session.
        new Request(STARTING_PAGE, { credentials: 'omit', cache: 'reload' }),
        ...STARTING_FILES,
      ]),
    ),
  );
});

self.addEventListener('activate', (event) => {
  // Drop the caches of older versions of this file, then take control of open pages.
  event.waitUntil(
    caches
      .keys()
      .then((names) => Promise.all(names.filter((n) => n !== CACHE).map((n) => caches.delete(n))))
      .then(() => self.clients.claim()),
  );
});

// The "starting up" page reports that the app answers, just before it loads the wanted page.
self.addEventListener('message', (event) => {
  if (event.data === 'app-is-awake') {
    awakeUntil = Date.now() + STAYS_AWAKE_MS;
    event.ports[0]?.postMessage('ok');
  }
});

// An error from Cloud Run itself. Every answer of the app carries its Content-Security-Policy
// (SecurityHeadersFilter), also its own error pages, and those must be shown as they are.
const isFromSleepingApp = (response) =>
  (response.status >= 500 || response.status === 429) &&
  !response.headers.has('Content-Security-Policy');

const openPage = async (request) => {
  const answer = fetch(request);
  let timer;
  const patience = new Promise((resolve) => {
    timer = setTimeout(resolve, PATIENCE_MS, null);
  });
  // A failed request (offline) throws here, and the browser shows its own error page as before.
  const response = await Promise.race([answer, patience]).finally(() => clearTimeout(timer));
  if (response && !isFromSleepingApp(response)) {
    awakeUntil = Date.now() + STAYS_AWAKE_MS;
    return response;
  }
  const startingPage = await caches.match(STARTING_PAGE, { ignoreVary: true });
  if (!startingPage) {
    return answer;
  }
  // The first request goes on and keeps waking the app; only its answer is no longer needed.
  // Loading the address twice is safe, because a GET changes nothing in this app.
  answer.catch(() => {});
  return startingPage;
};

self.addEventListener('fetch', (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (
    request.mode === 'navigate' &&
    request.method === 'GET' &&
    url.origin === self.location.origin &&
    !NEVER_STARTING.test(url.pathname)
  ) {
    if (Date.now() >= awakeUntil) {
      event.respondWith(openPage(request));
    }
    return; // Awake: the browser loads the page normally.
  }
  if (request.method !== 'GET' || url.origin !== self.location.origin || !STATIC_PATHS.test(url.pathname)) {
    return; // Not ours to cache: the browser handles it normally.
  }
  event.respondWith(
    caches.open(CACHE).then(async (cache) => {
      const cached = await cache.match(request);
      const refresh = fetch(request).then((response) => {
        if (response.ok) {
          cache.put(request, response.clone());
        }
        return response;
      });
      if (cached) {
        refresh.catch(() => {}); // Offline: keep the cached copy, ignore the failed refresh.
        return cached;
      }
      return refresh;
    }),
  );
});

// The "starting up" page (#212, starting/page.jte). The service worker shows it when the app does
// not answer because it is still waking up. It is a copy kept in the browser, so no server chose its
// language or theme: this script does both, waits until the app is up and then opens the page the
// person asked for. An external file because the CSP forbids inline scripts.
(() => {
  const ASK_EVERY_MS = 2000;
  // One question may hang this long: while the app starts, Cloud Run holds the request until then.
  const ANSWER_WITHIN_MS = 20000;
  // Then stop asking, so a forgotten tab can never keep the app or its database awake (D11).
  const GIVE_UP_AFTER_MS = 90000;

  // The server reads the theme from this cookie (Theme.COOKIE_NAME); here the script has to.
  const theme = document.cookie.match(/(?:^|; )mm_theme=(light|dark|system)(?:;|$)/);
  if (theme) {
    document.documentElement.dataset.theme = theme[1];
  }

  // The page holds both languages. The language cookie is hidden from scripts, so sw-register.js
  // notes the language of the last page. Without a note Hungarian stays, the app's default.
  let language = null;
  try {
    language = localStorage.getItem('mm_last_language');
  } catch (blocked) {
    // Storage can be switched off; the default is fine.
  }
  const texts = [...document.querySelectorAll('[data-starting-language]')];
  if (texts.some((text) => text.dataset.startingLanguage === language)) {
    document.documentElement.lang = language;
    texts.forEach((text) => {
      text.hidden = text.dataset.startingLanguage !== language;
    });
  }

  const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

  const isAwake = async () => {
    try {
      const answer = await fetch('/actuator/health', {
        cache: 'no-store',
        credentials: 'omit',
        signal: AbortSignal.timeout(ANSWER_WITHIN_MS),
      });
      return answer.ok;
    } catch (notYet) {
      return false;
    }
  };

  // Tells the worker that the app is up, so on a slow connection it lets the next page load through
  // instead of showing this page again, for ever. Waits for its answer, but not for long.
  const tellWorker = () =>
    Promise.race([
      pause(1000),
      new Promise((resolve) => {
        const worker = navigator.serviceWorker?.controller;
        if (!worker) {
          resolve();
          return;
        }
        const channel = new MessageChannel();
        channel.port1.onmessage = resolve;
        worker.postMessage('app-is-awake', [channel.port2]);
      }),
    ]);

  const openWantedPage = () => {
    // The worker shows this page under the address the person wanted, so loading it again is enough.
    if (location.pathname === '/starting') {
      location.replace('/');
    } else {
      location.reload();
    }
  };

  const show = (state) => {
    document.querySelectorAll('[data-starting-state]').forEach((part) => {
      part.hidden = part.dataset.startingState !== state;
    });
  };

  const wait = async () => {
    show('waiting');
    const stopAt = Date.now() + GIVE_UP_AFTER_MS;
    while (Date.now() < stopAt) {
      if (await isAwake()) {
        await tellWorker();
        openWantedPage();
        return;
      }
      await pause(ASK_EVERY_MS);
    }
    show('gave-up');
  };

  document.querySelectorAll('[data-starting-retry]').forEach((button) => {
    button.addEventListener('click', wait);
  });
  wait();
})();

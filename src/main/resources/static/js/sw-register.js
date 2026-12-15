// Registers the service worker (an external file because the CSP forbids inline scripts).
// The worker is what makes the app installable; it keeps static assets and the "starting up" page, never household data (see sw.js).
if ('serviceWorker' in navigator) {
  // For the "starting up" page (#212), which has to pick its language without the server.
  try {
    localStorage.setItem('mm_last_language', document.documentElement.lang);
  } catch (blocked) {
    // Storage can be switched off; that page then uses the default language.
  }
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch((error) => {
      console.warn('Service worker registration failed', error);
    });
  });
}

/* The site's one behavior: copy the install line, honestly.
   The button holds its three states as three keyed spans, so the
   I18n Kit translates each one like any other text, and each still
   says its English when no catalog loaded. This script shows one of
   them; it writes no word of its own.
   A screen reader says the button's label, not the state inside it,
   so the state a click reaches is also said in a polite live region:
   the shown span's own words, already in the reader's language. At
   rest the region is empty and nothing is said. */
const btn = document.getElementById('copy-install');
if (btn) {
  const status = document.getElementById('copy-status');
  const show = (id, said) => {
    for (const state of btn.children) {
      state.hidden = state.id !== id;
      if (status && state.id === id) {
        status.textContent = said ? state.textContent : null;
      }
    }
  };
  btn.addEventListener('click', async () => {
    const line = document.getElementById('install-line').textContent;
    try {
      await navigator.clipboard.writeText(line);
      show('copy-done', true);
    } catch (e) {
      show('copy-failed', true);
    }
    setTimeout(() => show('copy-ready', false), 2000);
  });
}
/* Language buttons ride the I18n Kit's setLocale. */
for (const b of document.querySelectorAll('[data-setlocale]')) {
  b.addEventListener('click', () => setLocale(b.getAttribute('data-setlocale')));
}
/* The hero note tells the truth about WHO is serving this page: the
   local text ("served to you by the app itself") is only true when
   the app is serving it — on the public deploy (GitHub Pages) the
   web variant shows instead. */
const LOCAL_HOSTS = ['127.0.0.1', 'localhost', '[::1]', '::1'];
if (!LOCAL_HOSTS.includes(location.hostname)) {
  const local = document.getElementById('note-local');
  const web = document.getElementById('note-web');
  if (local && web) {
    local.hidden = true;
    web.hidden = false;
  }
}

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
/* What moves for longer than five seconds can be stopped. Stopped, the clip
   is its still, and whoever asked their system for less motion is shown
   that one from the start and needs no button. Without this script nothing
   would answer the button, so the page keeps it hidden. */
const clip = document.getElementById('clip');
const stop = document.getElementById('clip-stop');
if (clip && stop) {
  const moving = clip.getAttribute('src');
  const calm = matchMedia('(prefers-reduced-motion: reduce)');
  const button = () => { stop.hidden = calm.matches; };
  calm.addEventListener('change', button);
  button();
  stop.addEventListener('click', () => {
    const plays = clip.getAttribute('src') === moving;
    clip.src = plays ? clip.dataset.still : moving;
    stop.children[0].hidden = plays;
    stop.children[1].hidden = !plays;
  });
}
/* Language buttons ride the I18n Kit's setLocale. */
for (const b of document.querySelectorAll('[data-setlocale]')) {
  b.addEventListener('click', () => setLocale(b.getAttribute('data-setlocale')));
}
/* A guide that exists in fifteen languages opens in the one this page is
   read in. The I18n Kit says which by the document's own language, so the
   links follow it, whoever changed it. */
const followLanguage = () => {
  const tag = document.documentElement.lang;
  const ending = tag && tag !== 'en' ? '.' + tag + '.md' : '.md';
  for (const a of document.querySelectorAll('[data-in-your-language]')) {
    a.href = a.href.replace(/(\.[a-z]{2})?\.md$/, ending);
  }
};
new MutationObserver(followLanguage)
  .observe(document.documentElement, { attributes: true, attributeFilter: ['lang'] });
followLanguage();

/* i18n.js — internationalization starter (NMOX I18n Kit)
   Dependency-free and readable: a catalog per locale in
   ./locales/<tag>.json, applied to every element carrying
   data-i18n="key". Own this file: the kit never rewrites it.

   Markup:   <h1 data-i18n="app.title"></h1>
   Heard:    <img alt="" data-i18n-alt="hero.alt">
   Switch:   setLocale('es')
   Add one:  copy locales/en.json, translate the values. */

const I18N = {
  locale: 'en',
  messages: {},
  // words in an attribute are read and heard too: an element
  // carrying data-i18n-<name>="key" gets that attribute set
  attributes: ['alt', 'aria-label', 'title', 'placeholder'],
  // how many times a language has been asked for: the newest
  // call wins, however late an older catalog arrives
  asked: 0,
};

async function setLocale(tag) {
  const mine = ++I18N.asked;
  const res = await fetch(`locales/${tag}.json`);
  // two calls can overlap (the first load, then a click; two
  // quick clicks) and the network answers in its own order:
  // a call that is no longer the newest changes nothing
  if (mine !== I18N.asked) return;
  if (!res.ok) {
    console.warn(`i18n: no catalog for "${tag}", staying on "${I18N.locale}"`);
    return;
  }
  const messages = await res.json();
  if (mine !== I18N.asked) return;
  I18N.messages = messages;
  I18N.locale = tag;
  // keep the document's language claim TRUE — screen readers
  // pick pronunciation from it, and CSS/:lang() keys off it
  document.documentElement.lang = tag;
  // and its direction: a right-to-left language mirrors the
  // whole page, not just the words inside it
  document.documentElement.dir =
    ['ar', 'he', 'fa', 'ur'].includes(tag) ? 'rtl' : 'ltr';
  applyTranslations();
}

function t(key) {
  // a missing key returns the key itself — visible in the UI,
  // never a silent blank
  return I18N.messages[key] ?? key;
}

function applyTranslations() {
  for (const el of document.querySelectorAll('[data-i18n]')) {
    el.textContent = t(el.getAttribute('data-i18n'));
  }
  for (const name of I18N.attributes) {
    for (const el of document.querySelectorAll(`[data-i18n-${name}]`)) {
      el.setAttribute(name, t(el.getAttribute(`data-i18n-${name}`)));
    }
  }
}

// first load: the visitor's language if a catalog exists,
// English otherwise
setLocale((navigator.language || 'en').split('-')[0]);

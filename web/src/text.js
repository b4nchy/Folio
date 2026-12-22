import { app, loadDocument, ready, fail } from './common.js';

(async () => {
  try {
    const buf = await loadDocument();
    let text;
    try { text = new TextDecoder('utf-8', { fatal: true }).decode(buf); }
    catch (_) { text = new TextDecoder('windows-1252').decode(buf); }
    const pre = document.createElement('pre');
    pre.className = 'plain-text';
    pre.textContent = text;
    app().appendChild(pre);
    ready({ pages: 0 });
  } catch (e) {
    fail(e);
  }
})();

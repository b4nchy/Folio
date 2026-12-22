const params = new URLSearchParams(location.search);

export function post(msg) {
  try {
    if (window.FolioBridge) window.FolioBridge.post(JSON.stringify(msg));
    else console.log('[bridge]', JSON.stringify(msg));
  } catch (e) { /* ignore */ }
}

export async function loadDocument() {
  const src = params.get('src') || '/doc/current';
  const res = await fetch(src);
  if (!res.ok) throw new Error('Could not read the file (' + res.status + ')');
  return res.arrayBuffer();
}

export function app() {
  return document.getElementById('app');
}

/** Fade the finished document in and tell the app it is ready. */
export function ready(info) {
  requestAnimationFrame(() => {
    document.body.classList.add('ready');
    post(Object.assign({ type: 'loaded' }, info || {}));
    // Let the app know how long the document is, once layout has settled.
    setTimeout(() => window.folioReport && window.folioReport(), 250);
  });
}

export function fail(err) {
  console.error(err);
  post({ type: 'error', message: (err && err.message) || String(err) });
}

/**
 * Scales fixed-width content (Word pages, slides) so it fits the screen width.
 * Uses CSS zoom so layout and pinch-zoom stay crisp.
 */
export function fitToWidth(el, contentWidth, padding = 24) {
  const apply = () => {
    const avail = Math.max(200, document.documentElement.clientWidth - padding);
    const z = Math.min(1, avail / contentWidth);
    el.style.zoom = String(z);
  };
  apply();
  let t;
  window.addEventListener('resize', () => { clearTimeout(t); t = setTimeout(apply, 80); });
  return apply;
}

/** Reports which page/slide is most visible so the app can show "3 / 12". */
export function trackPages(pages) {
  if (!pages.length || !('IntersectionObserver' in window)) return;
  const ratios = new Map();
  let last = -1;
  const io = new IntersectionObserver((entries) => {
    entries.forEach((e) => ratios.set(e.target, e.intersectionRatio));
    let best = 0, bestR = -1;
    pages.forEach((p, i) => { const r = ratios.get(p) || 0; if (r > bestR) { bestR = r; best = i; } });
    if (best !== last) { last = best; post({ type: 'page', page: best + 1, total: pages.length }); }
  }, { threshold: [0, 0.25, 0.5, 0.75, 1] });
  pages.forEach((p) => io.observe(p));
}

/** Lets the app jump to a page: window.folioGoTo(n). */
export function enableGoTo(pages) {
  window.folioGoTo = (n) => {
    const el = pages[Math.max(0, Math.min(pages.length - 1, n - 1))];
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };
}

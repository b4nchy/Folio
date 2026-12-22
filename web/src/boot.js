// Reads theme + document type from the URL, then loads the matching renderer bundle.
(function () {
  var p = new URLSearchParams(location.search);
  var root = document.documentElement.style;
  var vars = ['bg', 'surface', 'on-surface', 'on-surface-variant', 'outline', 'outline-variant', 'primary', 'on-primary', 'primary-container', 'on-primary-container', 'surface-container', 'surface-container-high'];
  vars.forEach(function (v) {
    var val = p.get(v);
    if (val && /^[0-9a-fA-F]{6,8}$/.test(val)) root.setProperty('--' + v, '#' + val);
  });
  if (p.get('dark') === '1') document.documentElement.classList.add('dark');
  ['top', 'bottom'].forEach(function (k) {
    var n = parseFloat(p.get(k));
    if (n >= 0) root.setProperty('--' + k + '-inset', n + 'px');
  });

  // The app tells us when its toolbar hides, so sticky headers can slide up.
  window.folioChrome = function (visible) {
    // Sheet headers stick inside a box padded by the toolbar height; a negative
    // offset lets them slide up into that space when the toolbar hides.
    root.setProperty('--sticky-top', visible ? '0px' : 'calc(-1 * var(--top-inset, 0px))');
  };

  // Scroll position for the app's drag-to-page scroller.
  // Sheets scroll inside .sheet-host; everything else scrolls the page.
  function scroller() {
    return document.querySelector('.sheet-host') || document.scrollingElement || document.documentElement;
  }
  var queued = false;
  window.folioReport = function () {
    queued = false;
    var el = scroller();
    var max = el.scrollHeight - el.clientHeight;
    window.FolioBridge && FolioBridge.post(JSON.stringify({
      type: 'scroll',
      f: max > 0 ? Math.min(1, Math.max(0, el.scrollTop / max)) : 0,
      long: max > el.clientHeight * 1.5,
    }));
  };
  // Capture phase so scrolling inside .sheet-host is seen too.
  document.addEventListener('scroll', function () {
    if (!queued) { queued = true; requestAnimationFrame(window.folioReport); }
  }, true);
  window.folioScrollTo = function (f) {
    var el = scroller();
    el.scrollTop = f * (el.scrollHeight - el.clientHeight);
  };

  // A plain tap (not on a control) toggles the app's toolbars.
  document.addEventListener('click', function (e) {
    if (e.target.closest && e.target.closest('button, a, input, .sheet-tabs')) return;
    if (window.getSelection && String(window.getSelection())) return;
    window.FolioBridge && FolioBridge.post(JSON.stringify({ type: 'tap' }));
  });
  var type = (p.get('type') || '').toLowerCase();
  var bundles = { docx: 'docx.js', xlsx: 'xlsx.js', pptx: 'pptx.js', text: 'text.js' };
  var file = bundles[type];
  if (!file) {
    window.FolioBridge && FolioBridge.post(JSON.stringify({ type: 'error', message: 'Unsupported type' }));
    return;
  }
  var s = document.createElement('script');
  s.src = file;
  document.body.appendChild(s);
})();

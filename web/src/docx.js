import { renderAsync } from 'docx-preview';
import { app, loadDocument, ready, fail, fitToWidth, trackPages, enableGoTo } from './common.js';

(async () => {
  try {
    const buf = await loadDocument();
    const host = document.createElement('div');
    host.className = 'docx-host';
    app().appendChild(host);
    await renderAsync(buf, host, undefined, {
      className: 'docx',
      inWrapper: true,
      breakPages: true,
      ignoreLastRenderedPageBreak: true,
      renderHeaders: true,
      renderFooters: true,
      renderFootnotes: true,
      renderEndnotes: true,
      useBase64URL: true,
      experimental: true,
    });
    const pages = Array.from(host.querySelectorAll('section.docx'));
    const width = pages.reduce((m, p) => Math.max(m, p.offsetWidth), 0) || 816;
    fitToWidth(host, width, 24);
    trackPages(pages);
    enableGoTo(pages);
    ready({ pages: pages.length });
  } catch (e) {
    fail(e);
  }
})();

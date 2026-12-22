import JSZip from 'jszip';
import { init } from 'pptx-preview';
import { app, loadDocument, ready, fail, fitToWidth, trackPages, enableGoTo } from './common.js';

const BASE_WIDTH = 960;

/**
 * Some apps list parts in [Content_Types].xml that are not in the file.
 * PowerPoint ignores them; the renderer does not, so drop them first.
 */
async function repair(buf) {
  try {
    const zip = await JSZip.loadAsync(buf);
    const ctFile = zip.file('[Content_Types].xml');
    if (!ctFile) return { buf, zip };
    const ct = await ctFile.async('string');
    let changed = false;
    const fixed = ct.replace(/<Override\b[^>]*PartName="\/([^"]+)"[^>]*\/>/g, (tag, part) => {
      if (zip.file(part)) return tag;
      changed = true;
      return '';
    });
    if (!changed) return { buf, zip };
    zip.file('[Content_Types].xml', fixed);
    const out = await zip.generateAsync({ type: 'arraybuffer', compression: 'STORE' });
    return { buf: out, zip };
  } catch (_) {
    return { buf, zip: null };
  }
}

async function slideAspect(zip) {
  try {
    const xml = await zip.file('ppt/presentation.xml').async('string');
    const tag = /<p:sldSz[^>]*>/.exec(xml);
    if (tag) {
      const cx = /cx="(\d+)"/.exec(tag[0]);
      const cy = /cy="(\d+)"/.exec(tag[0]);
      if (cx && cy && +cx[1] > 0) return +cy[1] / +cx[1];
    }
  } catch (_) { /* fall through */ }
  return 9 / 16;
}

(async () => {
  try {
    const { buf, zip } = await repair(await loadDocument());
    const aspect = zip ? await slideAspect(zip) : 9 / 16;
    const height = Math.round(BASE_WIDTH * aspect);
    const host = document.createElement('div');
    host.className = 'pptx-host';
    app().appendChild(host);
    const previewer = init(host, { width: BASE_WIDTH, height, mode: 'list' });
    await previewer.preview(buf);
    const slides = Array.from(host.querySelectorAll('.pptx-preview-slide-wrapper'));
    if (!slides.length) throw new Error('This presentation has no slides that can be shown');
    slides.forEach((s, i) => {
      s.classList.add('slide');
      s.dataset.n = String(i + 1);
    });
    fitToWidth(host, BASE_WIDTH, 24);
    trackPages(slides);
    enableGoTo(slides);
    ready({ pages: slides.length });
  } catch (e) {
    fail(e);
  }
})();

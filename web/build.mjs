// Bundles the document renderers into the Android app's assets.
import { build } from 'esbuild';
import { mkdirSync, copyFileSync, readFileSync } from 'node:fs';

// pptx-preview falls back to a Chinese placeholder ("chart title") for charts
// with an automatic title, and throws Chinese error text. Swap both for English.
const patchPptxPreview = {
  name: 'patch-pptx-preview',
  setup(b) {
    b.onLoad({ filter: /pptx-preview\.es\.js$/ }, (args) => {
      let src = readFileSync(args.path, 'utf8');
      src = src.replace('||"图表标题"', '||""');
      src = src.replace('"文件不存在"', '"Part of the file is missing"');
      return { contents: src, loader: 'js' };
    });
  },
};
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, '..', 'app', 'src', 'main', 'assets', 'viewer');
mkdirSync(out, { recursive: true });

await build({
  entryPoints: ['docx', 'xlsx', 'pptx', 'text'].map((n) => join(here, 'src', n + '.js')),
  bundle: true,
  minify: true,
  format: 'iife',
  target: ['chrome90'],
  outdir: out,
  legalComments: 'none',
  define: { 'process.env.NODE_ENV': '"production"', global: 'window' },
  logLevel: 'info',
  plugins: [patchPptxPreview],
});

for (const f of ['viewer.html', 'viewer.css', 'boot.js']) copyFileSync(join(here, 'src', f), join(out, f));
// The licenses of the bundled libraries travel with the app.
copyFileSync(join(here, '..', 'THIRD_PARTY_NOTICES.txt'), join(out, 'THIRD_PARTY_NOTICES.txt'));
console.log('viewer assets ->', out);

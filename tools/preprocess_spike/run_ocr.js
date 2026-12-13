const { createWorker } = require('tesseract.js');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const OCR_ROOT = path.join(__dirname, '..', 'ocr_bench');
const DATA = path.join(OCR_ROOT, '.local', 'tessdata', 'fast');

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}

function listPng(dir) {
  return fs.readdirSync(dir).filter((name) => name.endsWith('.png')).sort();
}

async function runDir(worker, dir) {
  const results = [];
  for (const name of listPng(dir)) {
    const file = path.join(dir, name);
    const started = process.hrtime.bigint();
    const { data } = await worker.recognize(file);
    const elapsedMs = Number(process.hrtime.bigint() - started) / 1e6;
    results.push({
      image: name,
      text: data.text,
      confidence: data.confidence,
      elapsedMs: Math.round(elapsedMs * 100) / 100,
    });
    process.stdout.write(
      `${path.basename(dir)} ${name}: conf ${data.confidence.toFixed(1)}% ${elapsedMs.toFixed(0)}ms\n`,
    );
  }
  return results;
}

async function main() {
  const args = process.argv.slice(2);
  if (args.length < 2) {
    console.error('usage: node run_ocr.js <original-dir> <processed-dir> [out-dir]');
    process.exit(1);
  }
  const originalDir = path.resolve(args[0]);
  const processedDir = path.resolve(args[1]);
  const outDir = args[2] ? path.resolve(args[2]) : path.join(__dirname, 'results');
  fs.mkdirSync(outDir, { recursive: true });

  const worker = await createWorker('mya+eng', 1, {
    langPath: DATA,
    gzip: false,
    cacheMethod: 'none',
  });
  await worker.setParameters({ tessedit_pageseg_mode: '6' });

  const before = await runDir(worker, originalDir);
  const after = await runDir(worker, processedDir);
  await worker.terminate();

  const payload = {
    generatedAt: new Date().toISOString(),
    engine: {
      name: 'Tesseract (tesseract.js WASM)',
      tesseractJs: require('tesseract.js/package.json').version,
      core: require('tesseract.js-core/package.json').version,
      oem: 1,
      psm: 6,
      langs: 'mya+eng',
      dataVariant: 'tessdata_fast',
      host: 'Windows desktop, Node ' + process.version,
    },
    models: ['mya', 'eng'].map((lang) => ({
      language: lang,
      file: path.relative(OCR_ROOT, path.join(DATA, `${lang}.traineddata`)),
      bytes: fs.statSync(path.join(DATA, `${lang}.traineddata`)).size,
      sha256: sha256(path.join(DATA, `${lang}.traineddata`)),
    })),
    corpus: {
      originalDir: path.relative(process.cwd(), originalDir),
      processedDir: path.relative(process.cwd(), processedDir),
    },
    before,
    after,
  };
  const outFile = path.join(outDir, 'raw_ocr_variants.json');
  fs.writeFileSync(outFile, JSON.stringify(payload, null, 2) + '\n');
  console.log(`wrote ${outFile}`);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

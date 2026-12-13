#!/usr/bin/env node
/*
 * P0.13 Myanmar handwriting control. Runs the printed Myanmar Tesseract model on one
 * Burmese sentence written by 20 different writers (BHSD). Tesseract is a printed-text
 * engine, so this measures the gap between the only readily Android-deployable Myanmar
 * OCR and real handwriting. Raw text stays in `.local/`; committed results are scores.
 *
 * Usage: node tools/handwriting_spike/benchmark_burmese.js
 */

const { createWorker } = require('tesseract.js');
const fs = require('fs');
const path = require('path');

const ROOT = __dirname;
const LOCAL = path.join(ROOT, '.local', 'bhsd');
const DATA = path.join(ROOT, '.local', 'tessdata', 'fast');

const CONFIGS = [
  { id: 'mya_fast_psm7', psm: 7, notes: 'Burmese LSTM fast, single text line' },
  { id: 'mya_fast_psm13', psm: 13, notes: 'Burmese LSTM fast, raw line' },
];

async function runConfig(config, samples) {
  const worker = await createWorker('mya', 1, {
    langPath: DATA,
    gzip: false,
    cacheMethod: 'none',
  });
  await worker.setParameters({ tessedit_pageseg_mode: String(config.psm) });
  const results = [];
  for (const sample of samples) {
    const started = process.hrtime.bigint();
    const { data } = await worker.recognize(path.join(ROOT, sample.image));
    const elapsedMs = Number(process.hrtime.bigint() - started) / 1e6;
    results.push({
      sample_id: sample.id,
      writer: sample.writer,
      text: data.text,
      confidence: data.confidence,
      elapsedMs: Math.round(elapsedMs * 100) / 100,
    });
    process.stdout.write(
      `${config.id} ${sample.id}: ${Math.round(data.confidence)}% ${Math.round(elapsedMs)}ms\n`,
    );
  }
  await worker.terminate();
  return results;
}

async function main() {
  const metadata = JSON.parse(
    fs.readFileSync(path.join(LOCAL, 'metadata.json'), 'utf8'),
  );
  const runs = [];
  for (const config of CONFIGS) {
    runs.push({
      id: config.id,
      engine: 'tesseract.js',
      langs: 'mya',
      psm: config.psm,
      notes: config.notes,
      results: await runConfig(config, metadata.samples),
    });
  }
  const payload = {
    generatedAt: new Date().toISOString(),
    engine: {
      name: 'Tesseract 5 LSTM (tesseract.js WASM)',
      tesseractJs: require('tesseract.js/package.json').version,
      dataVariant: 'tessdata_fast/mya',
      host: 'Windows desktop, Node ' + process.version,
      caveat:
        'Printed-text engine, not a Myanmar handwriting model; WASM desktop, not Android.',
    },
    dataset: {
      id: metadata.dataset,
      revision: metadata.revision,
      split: metadata.split,
      label: metadata.label,
      count: metadata.count,
    },
    runs,
  };
  fs.writeFileSync(
    path.join(ROOT, '.local', 'raw_burmese.json'),
    JSON.stringify(payload, null, 2) + '\n',
  );
  console.log('wrote .local/raw_burmese.json');
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

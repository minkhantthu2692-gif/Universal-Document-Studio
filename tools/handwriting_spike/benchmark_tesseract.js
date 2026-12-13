#!/usr/bin/env node
/*
 * P0.13 printed-OCR control on handwritten IAM lines. Tesseract is not a handwriting engine;
 * this measures how far the P0.8 printed baseline falls on handwriting. Raw text is written to
 * `.local/` only; committed results are score summaries.
 *
 * Usage: node tools/handwriting_spike/benchmark_tesseract.js
 */

const { createWorker } = require('tesseract.js');
const fs = require('fs');
const path = require('path');

const ROOT = __dirname;
const LOCAL = path.join(ROOT, '.local');
const IMAGES = path.join(LOCAL, 'iam');
const DATA = path.join(ROOT, '..', 'ocr_bench', '.local', 'tessdata', 'fast');

const CONFIGS = [
  { id: 'eng_fast_psm7', psm: 7, notes: 'English LSTM fast, single text line' },
  { id: 'eng_fast_psm13', psm: 13, notes: 'English LSTM fast, raw line' },
];

async function runConfig(config, samples) {
  const worker = await createWorker('eng', 1, {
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
    fs.readFileSync(path.join(LOCAL, 'iam', 'metadata.json'), 'utf8'),
  );
  const runs = [];
  for (const config of CONFIGS) {
    runs.push({
      id: config.id,
      engine: 'tesseract.js',
      langs: 'eng',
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
      dataVariant: 'tessdata_fast/eng',
      host: 'Windows desktop, Node ' + process.version,
      caveat: 'Printed-text engine, not a handwriting model; WASM desktop, not Android.',
    },
    dataset: {
      id: metadata.dataset,
      revision: metadata.revision,
      split: metadata.split,
      offset: metadata.offset,
      count: metadata.count,
    },
    runs,
  };
  fs.writeFileSync(
    path.join(LOCAL, 'raw_tesseract.json'),
    JSON.stringify(payload, null, 2) + '\n',
  );
  console.log('wrote .local/raw_tesseract.json');
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

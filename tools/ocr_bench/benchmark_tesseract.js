#!/usr/bin/env node
/*
 * P0.8 desktop feasibility run: Tesseract 5 LSTM (WASM) over the committed synthetic
 * Myanmar corpus. This measures relative accuracy and model size, not Android latency.
 *
 * Setup (git-ignored, see BENCHMARK.md):
 *   npm install tesseract.js@7.0.0
 *   .local/tessdata/fast/{mya,eng}.traineddata from tessdata_fast
 *
 * Usage: node tools/ocr_bench/benchmark_tesseract.js
 */

const { createWorker } = require('tesseract.js');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const ROOT = __dirname;
const CORPUS = path.join(ROOT, 'corpus');
const OUT = path.join(ROOT, 'results');
const DATA = path.join(ROOT, '.local', 'tessdata', 'fast');

const CONFIGS = [
  {
    id: 'mya_fast_psm3',
    langs: 'mya',
    psm: 3,
    appliesTo: (sample) => sample.script.startsWith('my'),
    notes: 'Myanmar LSTM fast, automatic page segmentation',
  },
  {
    id: 'mya_fast_psm6',
    langs: 'mya',
    psm: 6,
    appliesTo: (sample) => sample.script.startsWith('my'),
    notes: 'Myanmar LSTM fast, assume a single uniform text block',
  },
  {
    id: 'mya_eng_fast_psm3',
    langs: 'mya+eng',
    psm: 3,
    appliesTo: (sample) => sample.script === 'my+en',
    notes: 'Myanmar + English LSTM fast, automatic segmentation',
  },
  {
    id: 'eng_fast_control',
    langs: 'eng',
    psm: 3,
    appliesTo: (sample) => sample.script === 'en',
    notes: 'English LSTM fast control',
  },
];

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}

function modelInfo() {
  return ['mya', 'eng'].map((lang) => {
    const file = path.join(DATA, `${lang}.traineddata`);
    return {
      language: lang,
      file: path.relative(ROOT, file),
      bytes: fs.statSync(file).size,
      sha256: sha256(file),
    };
  });
}

async function runConfig(config, samples) {
  const worker = await createWorker(config.langs, 1, {
    langPath: DATA,
    gzip: false,
    cacheMethod: 'none',
  });
  if (config.psm !== 3) {
    await worker.setParameters({ tessedit_pageseg_mode: String(config.psm) });
  }
  const results = [];
  for (const sample of samples) {
    const started = process.hrtime.bigint();
    const { data } = await worker.recognize(path.join(CORPUS, sample.image));
    const elapsedMs = Number(process.hrtime.bigint() - started) / 1e6;
    results.push({
      sample_id: sample.id,
      script: sample.script,
      degradation: sample.degradation,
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
  const metadata = JSON.parse(fs.readFileSync(path.join(CORPUS, 'metadata.json'), 'utf8'));
  fs.mkdirSync(OUT, { recursive: true });
  const runs = [];
  for (const config of CONFIGS) {
    const samples = metadata.samples.filter(config.appliesTo);
    if (samples.length === 0) continue;
    const results = await runConfig(config, samples);
    runs.push({
      id: config.id,
      langs: config.langs,
      psm: config.psm,
      notes: config.notes,
      results,
    });
  }
  const payload = {
    generatedAt: new Date().toISOString(),
    engine: {
      name: 'Tesseract (tesseract.js WASM)',
      tesseractJs: require('tesseract.js/package.json').version,
      core: require('tesseract.js-core/package.json').version,
      oem: 1,
      dataVariant: 'tessdata_fast',
      host: 'Windows desktop, Node ' + process.version,
      caveat:
        'WASM desktop run; not an Android CPU/latency measurement. tessdata_best did ' +
        'not initialize in this tesseract.js build (missing DotProductSSE), so only the ' +
        'fast model was measured.',
    },
    corpus: {
      version: metadata.corpus_version,
      samples: metadata.samples.length,
      license: metadata.license,
    },
    models: modelInfo(),
    runs,
  };
  fs.writeFileSync(
    path.join(OUT, 'raw_tesseract.json'),
    JSON.stringify(payload, null, 2) + '\n',
  );
  console.log(`wrote ${path.join(OUT, 'raw_tesseract.json')}`);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

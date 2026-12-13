/*
 * P0.13 handwriting model run: TrOCR (small, handwritten) exported to ONNX and executed by
 * Transformers.js on the CPU. Raw text is written to `.local/` only.
 *
 * Usage: node tools/handwriting_spike/benchmark_trocr.mjs
 */

import { env, pipeline } from '@huggingface/transformers';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.dirname(fileURLToPath(import.meta.url));
const LOCAL = path.join(ROOT, '.local');

env.cacheDir = path.join(LOCAL, 'hf-cache');
env.allowLocalModels = false;

const MODEL = 'Xenova/trocr-small-handwritten';
const MODEL_REVISION = '02bea33ca09a70e2e2d91140a7e6e1a729606a5b';

function elapsedMs(started) {
  return Number(process.hrtime.bigint() - started) / 1e6;
}

async function main() {
  const metadata = JSON.parse(fs.readFileSync(path.join(LOCAL, 'iam', 'metadata.json'), 'utf8'));
  const loadStarted = process.hrtime.bigint();
  const recognizer = await pipeline('image-to-text', MODEL, {
    revision: MODEL_REVISION,
    dtype: 'q8',
    device: 'cpu',
  });
  const loadMs = elapsedMs(loadStarted);
  console.log(`loaded ${MODEL} in ${Math.round(loadMs)} ms`);

  const results = [];
  for (const sample of metadata.samples) {
    const started = process.hrtime.bigint();
    const output = await recognizer(path.join(ROOT, sample.image));
    const ms = elapsedMs(started);
    const text = Array.isArray(output)
      ? output.map((item) => item.generated_text || '').join(' ')
      : String(output.generated_text || output || '');
    results.push({
      sample_id: sample.id,
      text,
      elapsedMs: Math.round(ms * 100) / 100,
    });
    process.stdout.write(`${sample.id}: ${Math.round(ms)} ms\n`);
  }

  const payload = {
    generatedAt: new Date().toISOString(),
    engine: {
      name: 'TrOCR small handwritten (ONNX, Transformers.js)',
      model: MODEL,
      revision: MODEL_REVISION,
      dtype: 'q8',
      device: 'cpu',
      host: 'Windows desktop, Node ' + process.version,
      caveat: 'Desktop CPU; not an Android measurement. Model was trained on IAM.',
    },
    dataset: {
      id: metadata.dataset,
      revision: metadata.revision,
      split: metadata.split,
      offset: metadata.offset,
      count: metadata.count,
    },
    loadMs: Math.round(loadMs * 100) / 100,
    runs: [{ id: 'trocr_small_handwritten_q8', engine: 'transformers.js', notes: '', results }],
  };
  fs.writeFileSync(path.join(LOCAL, 'raw_trocr.json'), JSON.stringify(payload, null, 2) + '\n');
  console.log('wrote .local/raw_trocr.json');
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

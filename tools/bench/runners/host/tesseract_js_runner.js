#!/usr/bin/env node
/*
 * Host-only Tesseract.js adapter for the unified extraction benchmark (P2.16).
 *
 * Reads a runner request JSON, runs Tesseract.js WASM on image samples, and writes a
 * schema-v1 result JSON. Timings are desktop WASM wall times and must not be reported as
 * Android measurements. Model files are verified by bench.py before this runner starts;
 * this runner still fails closed with typed failures per sample. It never fabricates text
 * or confidence beyond what Tesseract.js returns.
 *
 * Usage:
 *   node tools/bench/runners/host/tesseract_js_runner.js --request req.json --response out.json
 */

'use strict';

const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

function parseArgs(argv) {
  const args = {};
  for (let i = 0; i < argv.length; i += 1) {
    if (argv[i] === '--request') args.request = argv[++i];
    else if (argv[i] === '--response') args.response = argv[++i];
  }
  if (!args.request || !args.response) {
    throw new Error('usage: tesseract_js_runner.js --request <file> --response <file>');
  }
  return args;
}

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const repoRoot = process.cwd();
  const request = JSON.parse(fs.readFileSync(args.request, 'utf8'));
  const config = request.config;
  const configId = request.configId;

  const moduleRoot = path.resolve(repoRoot, config.runner.moduleRoot || 'tools/ocr_bench');
  const { createWorker } = require(path.join(moduleRoot, 'node_modules', 'tesseract.js'));

  const modelFiles = (config.model && config.model.files) || [];
  if (modelFiles.length === 0) throw new Error('config.model.files is required');
  const tessdataDir = path.resolve(repoRoot, path.dirname(modelFiles[0].path));
  for (const model of modelFiles) {
    const file = path.resolve(repoRoot, model.path);
    if (!fs.existsSync(file)) throw new Error(`missing model file: ${model.path}`);
    if (sha256(file) !== model.sha256) throw new Error(`model sha256 mismatch: ${model.path}`);
  }

  const langs = config.parameters.langs;
  const psm = config.parameters.psm;
  const oem = config.parameters.oem || 1;
  let worker;
  const results = [];
  try {
    worker = await createWorker(langs, oem, {
      langPath: tessdataDir,
      gzip: false,
      cacheMethod: 'none',
    });
    if (psm !== 3) {
      await worker.setParameters({ tessedit_pageseg_mode: String(psm) });
    }
    for (const sample of request.samples) {
      const file = path.resolve(repoRoot, sample.file);
      const started = process.hrtime.bigint();
      try {
        const { data } = await worker.recognize(file);
        const elapsedMs = Number(process.hrtime.bigint() - started) / 1e6;
        results.push({
          sampleId: sample.id,
          configId,
          text: {
            raw: data.text,
            nfc: data.text.normalize('NFC'),
            methodHint: `tesseract.js-wasm oem ${oem} psm ${psm} ${langs}`,
          },
          regions: null,
          table: null,
          math: null,
          elements: null,
          confidence:
            typeof data.confidence === 'number' && Number.isFinite(data.confidence)
              ? [{ scope: 'page', value: data.confidence, scale: 'PERCENT_0_100' }]
              : null,
          timing: { warmMs: [Math.round(elapsedMs * 100) / 100] },
          failures: null,
        });
      } catch (error) {
        results.push({
          sampleId: sample.id,
          configId,
          text: null,
          regions: null,
          table: null,
          math: null,
          elements: null,
          confidence: null,
          timing: null,
          failures: [{ code: 'ENGINE_FAILURE', message: String(error && error.message ? error.message : error) }],
        });
      }
      process.stdout.write(`${sample.id}: done\n`);
    }
  } finally {
    if (worker) await worker.terminate();
  }

  fs.writeFileSync(
    args.response,
    JSON.stringify({ schemaVersion: 1, configId, results }, null, 2) + '\n',
    'utf8',
  );
}

main().catch((error) => {
  process.stderr.write(`${error && error.stack ? error.stack : error}\n`);
  process.exit(1);
});

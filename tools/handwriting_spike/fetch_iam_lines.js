#!/usr/bin/env node
/*
 * P0.13 handwriting corpus fetcher. Downloads a fixed slice of the public
 * Teklia/IAM-line test split (line images + transcriptions) from the Hugging Face
 * datasets-server into `.local/` (git-ignored). Only provenance and scores are committed;
 * the line images and transcriptions are not redistributed.
 *
 * Usage: node tools/handwriting_spike/fetch_iam_lines.js [count]
 */

const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const ROOT = __dirname;
const DATASET = 'Teklia/IAM-line';
const CONFIG = 'default';
const SPLIT = 'test';
const OFFSET = 0;
const COUNT = Number(process.argv[2] || 20);

const LOCAL = path.join(ROOT, '.local', 'iam');
const CORPUS = path.join(ROOT, 'corpus');

async function getJson(url) {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`${url} -> HTTP ${response.status}`);
  return response.json();
}

async function main() {
  fs.mkdirSync(LOCAL, { recursive: true });
  fs.mkdirSync(CORPUS, { recursive: true });

  const info = await getJson(`https://huggingface.co/api/datasets/${DATASET}`);
  const rowsUrl =
    `https://datasets-server.huggingface.co/rows?dataset=${encodeURIComponent(DATASET)}` +
    `&config=${CONFIG}&split=${SPLIT}&offset=${OFFSET}&length=${COUNT}`;
  const payload = await getJson(rowsUrl);
  if (!payload.rows || payload.rows.length === 0) {
    throw new Error('datasets-server returned no rows');
  }

  const samples = [];
  const provenance = [];
  for (const entry of payload.rows) {
    const id = `iam_${SPLIT}_${entry.row_idx}`;
    const image = entry.row.image;
    const text = entry.row.text;
    const target = path.join(LOCAL, `${id}.jpg`);
    if (!fs.existsSync(target)) {
      const response = await fetch(image.src);
      if (!response.ok) throw new Error(`${id} -> HTTP ${response.status}`);
      fs.writeFileSync(target, Buffer.from(await response.arrayBuffer()));
    }
    const bytes = fs.readFileSync(target);
    const sha256 = crypto.createHash('sha256').update(bytes).digest('hex');
    samples.push({
      id,
      row_idx: entry.row_idx,
      image: path.relative(ROOT, target),
      width: image.width,
      height: image.height,
      sha256,
      text,
    });
    provenance.push({
      id,
      row_idx: entry.row_idx,
      width: image.width,
      height: image.height,
      sha256,
    });
    process.stdout.write(`${id}: ${image.width}x${image.height} ${bytes.length} B\n`);
  }

  const local = {
    dataset: DATASET,
    revision: info.sha,
    config: CONFIG,
    split: SPLIT,
    offset: OFFSET,
    count: COUNT,
    license: info.cardData?.license || 'mit',
    retrievedAt: new Date().toISOString(),
    samples,
  };
  fs.writeFileSync(path.join(LOCAL, 'metadata.json'), JSON.stringify(local, null, 2) + '\n');

  const committed = {
    dataset: DATASET,
    revision: info.sha,
    config: CONFIG,
    split: SPLIT,
    offset: OFFSET,
    count: COUNT,
    license: info.cardData?.license || 'mit',
    licenseNote:
      'The Hugging Face dataset card declares MIT. The underlying IAM handwriting database ' +
      'has its own research-use terms; line images and transcriptions are downloaded locally ' +
      'and are not committed or redistributed by this repository.',
    retrieval:
      'node tools/handwriting_spike/fetch_iam_lines.js; rows are fetched in fixed order from ' +
      'the datasets-server API, so the same indices reproduce the measurement.',
    samples: provenance,
  };
  fs.writeFileSync(
    path.join(CORPUS, 'provenance.json'),
    JSON.stringify(committed, null, 2) + '\n',
  );
  console.log(`wrote ${path.join(LOCAL, 'metadata.json')} and corpus/provenance.json`);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

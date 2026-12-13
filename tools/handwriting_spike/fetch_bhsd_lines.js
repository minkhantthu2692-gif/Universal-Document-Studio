#!/usr/bin/env node
/*
 * P0.13 Myanmar handwriting corpus fetcher. Downloads one fixed Burmese sentence
 * (NAT_01) written by 20 different writers from the public BHSD dataset
 * (DatarrX/Burmese-Handwritten-Sentence-Dataset, CC BY 4.0) into `.local/`.
 * Holding the sentence constant isolates handwriting-style variation.
 *
 * The sentence images and transcriptions stay local (git-ignored); only
 * provenance (no text, no images) and score summaries are committed.
 *
 * Usage: node tools/handwriting_spike/fetch_bhsd_lines.js
 */

const crypto = require('crypto');
const fs = require('fs');
const path = require('path');
const sharp = require('sharp');

const ROOT = __dirname;
const DATASET = 'DatarrX/Burmese-Handwritten-Sentence-Dataset';
const REVISION = '7e5b96a1743446e0639c92fdc391ae532964c5ae';
const LABEL = 'NAT_01';
const WRITERS = Array.from({ length: 20 }, (_, i) => `Writer${String(i + 1).padStart(2, '0')}`);

const LOCAL = path.join(ROOT, '.local', 'bhsd');
const IMAGES = path.join(LOCAL, 'img');
const CORPUS = path.join(ROOT, 'corpus');

async function getJson(url) {
  const response = await fetch(url, { redirect: 'follow' });
  if (!response.ok) throw new Error(`${url} -> HTTP ${response.status}`);
  return response.json();
}

function imageUrl(writer, filename) {
  return (
    `https://huggingface.co/datasets/${DATASET}/resolve/${REVISION}/` +
    `Burmese_Handwritten_Sentence_Dataset/${writer}/${filename}`
  );
}

function indexAvailableWriters(siblings) {
  const fileLabel = LABEL.replace('_', '');
  const pattern = new RegExp(`^Burmese_Handwritten_Sentence_Dataset/(Writer\\d+)/${fileLabel}\\.(png|jpe?g)$`, 'i');
  const map = new Map();
  for (const entry of siblings) {
    const match = pattern.exec(entry.rfilename);
    if (match) map.set(match[1], `${fileLabel}.${match[2].toLowerCase()}`);
  }
  return map;
}

async function findLabelText() {
  let lastText = null;
  for (let offset = 0; offset < 2900; offset += 100) {
    const url =
      `https://datasets-server.huggingface.co/rows?dataset=${encodeURIComponent(DATASET)}` +
      `&config=default&split=train&offset=${offset}&length=100`;
    const payload = await getJson(url);
    for (const entry of payload.rows) {
      if (entry.row.label !== LABEL) continue;
      const text = entry.row.text;
      if (lastText !== null && lastText !== text) {
        throw new Error(`${LABEL} transcription is not stable across rows`);
      }
      lastText = text;
    }
    if (lastText !== null) return lastText;
    process.stdout.write(`scanning labels: ${offset + payload.rows.length}\n`);
  }
  throw new Error(`label ${LABEL} not found`);
}

async function main() {
  fs.mkdirSync(IMAGES, { recursive: true });
  fs.mkdirSync(CORPUS, { recursive: true });

  const info = await getJson(`https://huggingface.co/api/datasets/${DATASET}`);
  if (info.sha !== REVISION) {
    throw new Error(`dataset revision changed: expected ${REVISION}, got ${info.sha}`);
  }
  const text = await findLabelText();
  const available = indexAvailableWriters(info.siblings);
  const selected = WRITERS.filter((writer) => available.has(writer));
  if (selected.length !== WRITERS.length) {
    throw new Error(
      `expected ${WRITERS.length} writers with ${LABEL}, found ${selected.length}: ` +
        WRITERS.filter((writer) => !available.has(writer)).join(', '),
    );
  }

  const samples = [];
  const provenance = [];
  for (const writer of selected) {
    const filename = available.get(writer);
    const extension = path.extname(filename);
    const id = `bhsd_${writer}_${LABEL}`;
    const target = path.join(IMAGES, `${id}${extension}`);
    if (!fs.existsSync(target)) {
      const response = await fetch(imageUrl(writer, filename), { redirect: 'follow' });
      if (!response.ok) throw new Error(`${writer}/${filename} -> HTTP ${response.status}`);
      fs.writeFileSync(target, Buffer.from(await response.arrayBuffer()));
    }
    const bytes = fs.readFileSync(target);
    const meta = await sharp(bytes).metadata();
    const sha256 = crypto.createHash('sha256').update(bytes).digest('hex');
    samples.push({
      id,
      writer,
      label: LABEL,
      category: 'NAT',
      text,
      image: path.relative(ROOT, target),
      width: meta.width,
      height: meta.height,
      sha256,
    });
    provenance.push({
      id,
      writer,
      label: LABEL,
      category: 'NAT',
      width: meta.width,
      height: meta.height,
      sha256,
    });
    process.stdout.write(`${id}: ${meta.width}x${meta.height} ${bytes.length} B\n`);
  }

  const local = {
    dataset: DATASET,
    revision: REVISION,
    config: 'default',
    split: 'train',
    label: LABEL,
    count: samples.length,
    license: info.cardData?.license || 'cc-by-4.0',
    retrievedAt: new Date().toISOString(),
    samples,
  };
  fs.writeFileSync(path.join(LOCAL, 'metadata.json'), JSON.stringify(local, null, 2) + '\n');

  const committed = {
    dataset: DATASET,
    revision: REVISION,
    config: 'default',
    split: 'train',
    label: LABEL,
    count: samples.length,
    license: info.cardData?.license || 'cc-by-4.0',
    licenseNote:
      'BHSD is released under CC BY 4.0. Sentence images and transcriptions are downloaded ' +
      'locally and are not committed or redistributed by this repository.',
    retrieval:
      'node tools/handwriting_spike/fetch_bhsd_lines.js; one fixed sentence (NAT_01) from ' +
      'Writer01..Writer20 at a pinned dataset revision, so the same samples reproduce the measurement.',
    samples: provenance,
  };
  fs.writeFileSync(
    path.join(CORPUS, 'provenance_bhsd.json'),
    JSON.stringify(committed, null, 2) + '\n',
  );
  console.log(`wrote ${path.join(LOCAL, 'metadata.json')} and corpus/provenance_bhsd.json`);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});

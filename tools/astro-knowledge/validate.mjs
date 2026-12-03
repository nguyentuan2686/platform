import { readFileSync, readdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import Ajv2020 from 'ajv/dist/2020.js';

const contract = new URL('../../contracts/knowledge/astro-record.schema.json', import.meta.url);
const defaultDir = fileURLToPath(new URL('../../knowledge/astro/', import.meta.url));
const ajv = new Ajv2020({ allErrors: true });
const validateRecord = ajv.compile(readJson(contract));
const natalAspect = /^astro:aspect=([^-]+)-([^-]+)-([^-]+)$/u;
const pageLocator = /^([a-z][a-z0-9-]+)#p([1-9][0-9]*)(?:-([1-9][0-9]*))?$/u;
const sourceId = /^[a-z][a-z0-9-]+$/u;

function readJson(file) {
  return JSON.parse(readFileSync(file, 'utf8'));
}

function recordFiles(dir) {
  return readdirSync(dir, { withFileTypes: true })
    .flatMap((entry) => {
      const child = path.join(dir, entry.name);
      if (entry.isDirectory()) return recordFiles(child);
      return entry.isFile() && entry.name.endsWith('.jsonl') ? [child] : [];
    })
    .sort();
}

function meaningful(value) {
  return typeof value === 'string' && value.trim() !== '';
}

function isHttps(value) {
  return meaningful(value) && URL.canParse(value) && new URL(value).protocol === 'https:';
}

function validPageSpan({ printed_start_page: first, printed_end_page: last, section, chapter, scope }) {
  return Number.isSafeInteger(first) && first > 0 &&
    Number.isSafeInteger(last) && last >= first &&
    (meaningful(chapter) || meaningful(section)) && meaningful(scope);
}

function validateCatalogue(catalogue) {
  if (!catalogue || typeof catalogue !== 'object' || Array.isArray(catalogue) ||
      Object.keys(catalogue).length === 0) {
    throw new Error('sources.json must contain a non-empty catalogue');
  }
  for (const [id, source] of Object.entries(catalogue)) {
    if (!sourceId.test(id) || id.trim() !== id || !source ||
        !meaningful(source.author) || !meaningful(source.title) || !meaningful(source.edition) ||
        !isHttps(source.archive_url) || !isHttps(source.scan_url) ||
        !meaningful(source.license_basis?.text) ||
        !Array.isArray(source.license_basis?.evidence) ||
        source.license_basis.evidence.length === 0 ||
        !source.license_basis.evidence.every(isHttps) ||
        !Array.isArray(source.locators) || source.locators.length === 0 ||
        !source.locators.every((locator) => locator && validPageSpan(locator))) {
      throw new Error(`sources.json: incomplete source metadata for ${id}`);
    }
  }
}

function validateLocator(record, catalogue) {
  if (record.key.startsWith('astro:frame=')) return;
  const [, id, first, last = first] = pageLocator.exec(record.source_ref);
  if (!Object.hasOwn(catalogue, id)) {
    throw new Error(`unknown source ${id}`);
  }
  const start = Number(first);
  const end = Number(last);
  if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || start > end ||
      !catalogue[id].locators.some(({ printed_start_page, printed_end_page }) =>
        start >= printed_start_page && end <= printed_end_page)) {
    throw new Error(`locator outside a documented page range for ${id}`);
  }
}

/** Validates all rows. Only approved rows are returned as publishable. */
export function validateKnowledge(dir) {
  const catalogue = readJson(path.join(dir, 'sources.json'));
  validateCatalogue(catalogue);
  const firstSeen = new Map();
  const approved = [];
  const files = recordFiles(dir);
  for (const file of files) {
    const lines = readFileSync(file, 'utf8').split(/\r?\n/u);
    for (const [index, line] of lines.entries()) {
      if (!line.trim()) continue;
      const location = `${path.relative(dir, file)}:${index + 1}`;
      try {
        let record;
        try {
          record = JSON.parse(line);
        } catch {
          throw new Error('invalid JSON object');
        }
        if (!validateRecord(record)) {
          throw new Error(ajv.errorsText(validateRecord.errors));
        }
        const pair = natalAspect.exec(record.key);
        if (pair && pair[1] >= pair[3]) {
          throw new Error('natal aspect must use two distinct points in ascending key order');
        }
        validateLocator(record, catalogue);
        const identity = `${record.key}|${record.lang}`;
        if (firstSeen.has(identity)) {
          throw new Error(`duplicate key and language (first seen at ${firstSeen.get(identity)})`);
        }
        firstSeen.set(identity, location);
        if (record.status === 'approved') approved.push(record);
      } catch (error) {
        throw new Error(`${location}: ${error.message}`, { cause: error });
      }
    }
  }
  if (firstSeen.size === 0) throw new Error('knowledge directory contains no records');
  return { files: files.length, records: firstSeen.size, approved };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const report = validateKnowledge(process.argv[2] ?? defaultDir);
    console.log(`OK files=${report.files} records=${report.records} approved=${report.approved.length}`);
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}

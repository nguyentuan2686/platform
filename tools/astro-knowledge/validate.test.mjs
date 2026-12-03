import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { validateKnowledge } from './validate.mjs';

const row = {
  key: 'astro:planet=Sun:sign=Aries',
  school: 'tropical-v1',
  lang: 'vi',
  content: 'Một đoạn lời luận để thử validator.',
  source_ref: 'test-edition#p11',
  status: 'approved',
};
const catalogue = {
  'test-edition': {
    author: 'Test author',
    title: 'Test title',
    edition: 'First edition',
    archive_url: 'https://example.test/archive',
    scan_url: 'https://example.test/scan',
    license_basis: { text: 'Test basis', evidence: ['https://example.test/rights'] },
    locators: [
      { chapter: 'IV', printed_start_page: 11, printed_end_page: 13, scope: 'Aries' },
    ],
  },
};

function fixture(t, lines, sources = catalogue) {
  const dir = mkdtempSync(path.join(os.tmpdir(), 'astro-knowledge-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  writeFileSync(path.join(dir, 'sources.json'), JSON.stringify(sources));
  mkdirSync(path.join(dir, 'nested'));
  writeFileSync(path.join(dir, 'nested', 'sample.jsonl'), lines.map((value) =>
    typeof value === 'string' ? value : JSON.stringify(value)).join('\n'));
  return dir;
}

test('only approved rows enter the publishable set, and transit pairs keep their direction', (t) => {
  const aspect = { ...row, key: 'astro:aspect=Moon-square-Sun', source_ref: 'test-edition#p11-13' };
  const transit = { ...row, key: 'astro:transit:aspect=Sun-trine-Moon' };
  const frame = { ...row, key: 'astro:frame=opening', source_ref: 'original:frame' };
  const dir = fixture(t, [
    '', row, aspect, transit, frame,
    { ...row, lang: 'en', status: 'draft' },
    { ...row, lang: 'zh-Hant', status: 'hidden' },
  ]);
  assert.deepEqual(validateKnowledge(dir), { files: 1, records: 6, approved: [row, aspect, transit, frame] });
});

const invalidRows = [
  ['malformed JSON', '{broken', /invalid JSON object/],
  ['wrong prefix', { key: 'tuvi:frame=opening' }, /data\/key/],
  ['wrong school', { school: 'tropical;houses=equal' }, /data\/school/],
  ['wrong language', { lang: 'fr' }, /data\/lang/],
  ['invalid status', { status: 'published' }, /data\/status/],
  ['blank content', { content: ' ' }, /data\/content/],
  ['unexpected field', { extra: true }, /additional properties/],
  ['unknown source', { source_ref: 'missing-edition#p11' }, /unknown source/],
  ['malformed locator', { source_ref: 'test-edition#chapter-IV' }, /data\/source_ref/],
  ['out-of-range locator', { source_ref: 'test-edition#p11-14' }, /documented page range/],
  ['reversed locator', { source_ref: 'test-edition#p13-11' }, /documented page range/],
  ['unsafe endpoint after final newline', { key: `${row.key}\n` }, /data\/key/],
  ['Pluto', { key: 'astro:planet=Pluto:sign=Aries' }, /data\/key/],
  ['Chiron', { key: 'astro:transit:aspect=Moon-trine-Chiron' }, /data\/key/],
  ['house 13', { key: 'astro:planet=Venus:house=13' }, /data\/key/],
  ['reversed natal pair', { key: 'astro:aspect=Sun-square-Moon' }, /ascending key order/],
  ['same natal point', { key: 'astro:aspect=Moon-conjunction-Moon' }, /distinct points/],
  ['uncited frame', { key: 'astro:frame=opening' }, /data\/source_ref/],
  ['original frame citation on an interpretation', { source_ref: 'original:frame' }, /data\/source_ref/],
];

for (const [name, change, message] of invalidRows) {
  test(`rejects ${name} with its file and line`, (t) => {
    const dir = fixture(t, ['', typeof change === 'string' ? change : { ...row, ...change }]);
    assert.throws(() => validateKnowledge(dir), (error) =>
      error.message.startsWith(`nested${path.sep}sample.jsonl:2: `) && message.test(error.message));
  });
}

test('duplicates across files and status variants cannot pass', (t) => {
  const dir = fixture(t, [row]);
  writeFileSync(path.join(dir, 'second.jsonl'), JSON.stringify({ ...row, status: 'draft' }));
  assert.throws(() => validateKnowledge(dir), /second\.jsonl:1: duplicate key and language/);
});

test('an empty corpus fails closed', (t) => {
  const dir = fixture(t, ['']);
  assert.throws(() => validateKnowledge(dir), /contains no records/);
});

test('a source without evidence cannot validate its rows', (t) => {
  const dir = fixture(t, [row], {
    'test-edition': { ...catalogue['test-edition'], license_basis: { text: 'Missing evidence' } },
  });
  assert.throws(() => validateKnowledge(dir), /incomplete source metadata/);
});

test('the current Vietnamese corpus covers the default Sun, Moon, Asc and daily Moon slots', () => {
  const dir = fileURLToPath(new URL('../../knowledge/astro/', import.meta.url));
  const keys = new Set(validateKnowledge(dir).approved
    .filter((entry) => entry.lang === 'vi')
    .map((entry) => entry.key));
  const signs = [
    'Aries', 'Taurus', 'Gemini', 'Cancer', 'Leo', 'Virgo',
    'Libra', 'Scorpio', 'Sagittarius', 'Capricorn', 'Aquarius', 'Pisces',
  ];
  for (const sign of signs) {
    for (const prefix of ['astro:planet=Sun:sign=', 'astro:planet=Moon:sign=',
      'astro:angle=Asc:sign=', 'astro:transit:moon:sign=']) {
      assert.ok(keys.has(prefix + sign), `missing ${prefix + sign}`);
    }
  }
  for (let house = 1; house <= 12; house++) {
    assert.ok(keys.has(`astro:transit:moon:house=${house}`));
  }
  for (const phase of ['new', 'waxing-crescent', 'first-quarter', 'waxing-gibbous',
    'full', 'waning-gibbous', 'last-quarter', 'waning-crescent']) {
    assert.ok(keys.has(`astro:transit:moon:phase=${phase}`));
  }
});

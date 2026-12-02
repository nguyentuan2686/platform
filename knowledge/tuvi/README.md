# Tử vi knowledge

JSONL files, one record per line, imported by reading-tuvi when `KNOWLEDGE_DIR` points here.
Schema: `contracts/knowledge/tuvi-record.schema.json`. Identity is `(key, school, lang)`; re-importing
is idempotent and only changed records bump their `version`.

- `frames.vi.jsonl`: voice frames (key `tuvi:frame=<id>`), source_ref `original:frame`.
- `daily.vi.jsonl`: "Hôm nay" lines (key `tuvi:daily:area=<A>:level=<L>`), source_ref `original:daily`.
- `doctrine/*.vi.jsonl`: compiled doctrine (Plan F1.2b); imported recursively. Rules: `STYLE.md`, enforced by `KnowledgeQualityTest`.

Voice: Lão Thiên Cơ says "ta" and calls the reader "con"; 1 to 3 sentences per record (≤ 320 characters), see `STYLE.md`.
Placeholders allowed: `{palace}`, `{star}`, `{cuc}`, `{date}`, `{lunar}`, `{canchi}`.
Content rules: culture/entertainment tone; no fear, no death/illness/disaster predictions, no
remedies or paid offers; health lines are never medical advice. Only `approved` records are served.

Unpublishing: never delete a record from the JSONL files. Deleting a line leaves the database row
`approved` and still served. To unpublish, set `status: "hidden"`.

Star keys: adjective stars and ring stars share some keys (`PhiLiem`, `HoaCai`, `HamTri`,
`ThienDuc`), so doctrine under `tuvi:star=<Key>` applies to both placements.

## Computed rules and where they come from

reading-tuvi computes some conclusions in code instead of reading them from a record (spec
`docs/superpowers/specs/2026-11-29-qa-yearly-verdict-design.md`). The KB only words them:
`tuvi:frame=verdict_*` and `tuvi:frame=lifestage_*`. All rules below were approved by the owner on
2026-11-29.

- Yearly verdict and life stages: the point table of spec §2 and §9 (Tứ Hóa, lưu niên, đại hạn, Tuần,
  Triệt, love stars).
- Tuần/Triệt by life stage: Triệt counts only in tiền vận, Tuần only from trung vận. Source: oral
  tradition (khẩu truyền) "Triệt đáo tiền vận, Tuần đáo hậu vận". It is not found in 紫微斗數全書.
- Life-stage wording (owner 2026-12-02, spec §14): stages are said as tuổi trẻ, trung niên, về già,
  never with ages; a stage below bình "có thể gặp hạn" nhẹ (score 3), trung bình (2) or khá nặng (0–1);
  a heavy hạn closes with `tuvi:frame=lifestage_<topic>_vuot_han`, original copy.
- Main stars by life stage (`MainStarStages`, spec §13): each row cites the approved
  `tuvi:star=<S>:palace=<P>[:brightness=<B>]` record whose wording states the timing.

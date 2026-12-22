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

## Folk age omens (dân gian)

`folk.vi.jsonl`: 36 records, original copy of this project (`source_ref` `original:folk`,
`topic` `van-han`), never quoted from a book or website. They word the folk age omens that
reading-tuvi computes in `domain/folk` (`FolkAgeOmens`, spec
`docs/superpowers/specs/2026-12-20-age-omens-design.md`); they are not tử vi doctrine, and each line
says "theo cách xem tuổi dân gian".

Keys (built by `KeyCatalog.folk()` from the `domain/folk` enums):
`tuvi:folk=Intro`, `tuvi:folk=TamTai:pos=Dau|Giua|Cuoi`, `tuvi:folk=ThaiTue:rel=Truc|Xung|Hinh|Hai|Pha`,
`tuvi:folk=Sao:name=<CuuDieu>` (9), `tuvi:folk=Han:name=<BatHan>` (8),
`tuvi:folk=KimLau:kind=Than|The|Tu|LucSuc`, `tuvi:folk=HoangOc:cung=<HoangOc>` (6).

Gate: the folk part (the `HẠN THEO TUỔI (DÂN GIAN)` prompt line, `folk` of `GET /tuvi/year/{year}`,
the web block) is on only while `tuvi:folk=Intro` is `approved` (`FolkTexts.enabled()`). The file
ships as `draft`. The owner approves it by reading every line and switching the whole file to
`approved` in one small PR; `KnowledgeFilesTest` requires one status for the whole file, so the gate
never opens over a half-reviewed file. To switch it off again, set the whole file back to `draft`. The
book's lưu Thái Tuế ring (`doctrine/luu-thaitue.vi.jsonl`) is not behind this gate.

Sources and variants (for the owner to check):
- Cửu Diệu: checked against the 2027 table of xemlicham.com/sao-han/2027 for people born 1992–2000;
  all 9 positions match for men and women. The name "Vân Hớn" (some write "Vân Hán"). Nothing under
  tuổi mụ 10, because the table starts at 10.
- Bát hạn: checked against the age table of hoatieu.vn ("Bảng tính sao hạn"). Men and women born
  1971, year 2026, tuổi mụ 56, get Ngũ Mộ; matches ngaydep.com. Nothing under tuổi mụ 11, because the
  table starts at 11. Some books put tuổi 10 at Huỳnh Tuyền (men); not used.
- Hoang Ốc: counted as in the common articles (wiki.batdongsan.com.vn, hoatieu.vn). Examples in those
  sources: 45 falls on Tam Địa Sát, 33 on Lục Hoang Ốc. Nothing under tuổi mụ 10.
- Kim Lâu: by custom a wedding looks at the bride's age and building a house at the head of the
  household's. The system only has the asker's chart, so it computes it for the asker, and the prompt
  line says "theo tuổi của con".
- Tự hình: not counted separately (Thìn, Ngọ, Dậu, Hợi meeting themselves is already the năm tuổi).

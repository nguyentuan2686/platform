# Hỏi thầy: a computed verdict per asked year

Date: 2026-11-29. Status: approved by the owner (decisions in section 6); knowledge texts are drafts until he OKs them in the preview.

## Problem
"Tình duyên năm 26 và 27 của tôi ntn" now gets one paragraph per year, but each says only "Tứ Hóa năm không vào cung nào của chủ đề" plus filler. The owner wants a clear call per year (thuận / trắc trở, gặp / chưa gặp), and the reading must not be invented by the model: the verdict is **computed in the domain** from chart data and approved rules; the model (or the extractive template) only words it.

## 1. What the data has today
- chart-svc natal chart: per palace the branch, đại hạn range, major/minor stars with brightness and natal Tứ Hóa, adjective stars (Hồng Loan, Thiên Hỷ, Đào Hoa, Cô Thần, Quả Tú are among them), Tuần/Triệt.
- chart-svc yearly layer (`/tuvi/daily` → `yearly`): the lưu niên palace (lưu Mệnh), its branch and stem, and the year's Tứ Hóa (star + Lộc/Quyền/Khoa/Kỵ). **No lưu stars** (no lưu Hồng Loan, Thiên Hỷ, Đào Hoa, Lộc Tồn, Kình Đà).
- Knowledge base: palace, palace × Tứ Hóa (48), palace × Tuần/Triệt (24), the 14 major stars, star × palace (× brightness). **No record** for Hồng Loan, Thiên Hỷ, Đào Hoa, Cô Thần, Quả Tú; no rule for tam phương tứ chính, for a yearly verdict, or for the quality of a đại hạn per topic.
- Precedent: `TodayScorer` ("Hôm nay") is an approved computed heuristic (spec 14.1): mutagens on the area palace, Lộc +2, Quyền/Khoa +1, Kỵ −2 (daily), +1 when the day activates the area palace, −1 each for Tuần, Triệt; ≥ 2 Thuận, ≤ −2 Lưu ý, else Bình.

## 2. YearlyVerdict (domain, pure)
`YearlyVerdict.of(chart, topic, year, yearlyLayer)` → `Verdict(level, score, reasons)`; `reasons` are 1–3 `Reason(code, textVi)` each naming the chart fact it comes from, strongest first. Topic palace P = the topic's main palace (Phu Thê, Quan Lộc, Tài Bạch, ...); its tam phương tứ chính TP(P) = P, the opposite palace (branch + 6) and the two trines (branch ± 4): structure only, no doctrine.

Proposed points (mirror `TodayScorer`, section 6 Q1):
| Fact | Points |
|---|---|
| year's Hóa Lộc on a star in P / in TP(P) other than P | +2 / +1 |
| year's Hóa Quyền or Hóa Khoa in P / in TP(P) | +1 / 0 |
| year's Hóa Kỵ in P / in TP(P) | −2 / −1 |
| lưu niên palace = P / in TP(P) | +1 / 0 (the year "lights" the topic; its stars then count above) |
| year's Hóa Lộc / Kỵ on the lưu niên palace itself | +1 / −1 |
| đại hạn of that year = P or in TP(P), with natal Hóa Lộc / Kỵ there | +1 / −1 |
| P in Tuần, in Triệt (natal, every year) | −1 each |
| tình duyên only: Hồng Loan / Thiên Hỷ / Đào Hoa in the lưu niên palace or TP(P) | +1 each, max +2 (Q2, Q3) |
| tình duyên only: Cô Thần / Quả Tú in the lưu niên palace or P | −1 each (Q3) |

Levels (5): ≥ 4 rất thuận, 2–3 thuận, −1–1 bình, −3–−2 trắc trở, ≤ −4 nhiều trắc trở. A year with no fact at all is **bình** with the honest reason "năm này không có sao nào của năm tác động vào cung X và tam phương", never filler.

## 3. Wording per topic (section 6 Q4)
Per topic × level one approved outcome line, a tendency not a promise, never vague, e.g. tình duyên: rất thuận "duyên nở rộ, dễ gặp người hợp hoặc có tin vui", thuận "dễ gặp người hợp", bình "duyên đều đều, chưa có biến chuyển lớn", trắc trở "duyên chưa tới, dễ lỡ hẹn", nhiều trắc trở "tình cảm dễ chông chênh, nên chậm lại"; sự nghiệp thăng tiến / trì trệ; tài lộc thu tốt / hao. Stored as frames `tuvi:frame=verdict_<topic>_<level>` so they go through the knowledge review like any text.

## 4. Prompt, extractive, filter
- THỜI VẬN per year gains `KẾT LUẬN NĂM 2026: trắc trở – duyên chưa tới, dễ lỡ hẹn (lý do: Hóa Kỵ năm vào Thiên Di, xung chiếu Phu Thê; Quả Tú ở lưu Mệnh)`.
- Rule 8 adds: each year's paragraph opens with that year's KẾT LUẬN in plain words (the outcome line), then the reasons; no other verdict may be stated.
- The extractive paragraph: `Năm 2026 (năm nay): <outcome line>, vì <reasons>.` + the snippets of the facts behind the reasons.
- `AnswerFilter` rule `verdict`: for each asked year the answer must contain that year's level word or outcome keyword (a small per-level keyword set, e.g. "thuận", "trắc trở", "bình"); missing → reject → retry once → extractive. `KẾT LUẬN` becomes a leak literal.

## 5. Tests
Golden: generic fixture charts (several birth data, none of the owner's), years 2026–2028, per topic; verdicts must differ between years and between charts; a chart/year with no fact → bình with its reason. Filter, prompt and extractive tests as for the per-year change.

## 6. Owner decisions (2026-11-29)
- Q1 Points and thresholds of section 2: approved as proposed.
- Q2 Lưu stars: (b). chart-svc's yearly layer gains lưu Hồng Loan, lưu Thiên Hỷ and lưu Đào Hoa, placed by the standard rules from the flow year's branch (own branch and PR: Rust, contract `contracts/openapi/chart-svc.yaml`, docs/system). The layer field is optional, so reading-tuvi takes them as optional input: when present, a lưu love star in the lưu niên palace or TP(P) scores +1 (same row and cap as the natal ones, natal and lưu together at most +2); when absent (an older chart-svc), only the natal positions count.
- Q3 Missing knowledge: Claude drafts the records (`tuvi:star=HongLoan`, `ThienHy`, `DaoHoa`, `CoThan`, `QuaTu`) and the reason lines (`tuvi:frame=verdict_reason_<code>`) with `status: draft`.
- Q4 Outcome lines: Claude drafts `tuvi:frame=verdict_<topic>_<level>` for every topic × level, `status: draft`.

## 7. Drafts never reach prod before the owner's OK
Only `approved` records are served. A new setting `knowledge.serve-drafts` (`KNOWLEDGE_SERVE_DRAFTS`, default `false`) also serves `draft` records; only the local preview sets it; no k8s overlay (e2e, prod) sets it, and the default is pinned by a test. Without the drafts the verdict still works: the outcome line falls back to the level word alone ("thuận", "bình", "trắc trở"), and each reason to its fact text (e.g. "Hóa Kỵ năm vào Thiên Di, tam phương của Phu Thê"). On the owner's OK the records flip to `approved` in a follow-up commit.

## 8. Review list
Every drafted line goes into one review file for the owner (outside the repo, `C:\Claude_AI\.superpowers\qa-verdict-kb-review.md`), grouped by key, with the rule it supports.

## 9. Life stages: tiền, trung, hậu vận (owner feedback 2026-11-29)
The owner found the readings vague, with no clear conclusion. Each topic palace of the basic reading (Mệnh for vận chung, Phu Thê, Quan Lộc, Tài Bạch, Tật Ách, Phụ Mẫu) now opens with three computed conclusions, one per life stage, then its existing star lines. `LifeStageVerdict` (domain, pure) applies the section 2 table to the natal chart, with the đại hạn in place of the lưu niên:
- **Stages:** each đại hạn goes to tiền vận when its midpoint is before 31, trung vận before 51, hậu vận otherwise. Đại hạn starting after age 82 are left out. The stage line shows its ages (e.g. "Tiền vận (khoảng 6–35 tuổi)").
- **Every stage (natal facts):** Hóa Lộc in P +2, in the rest of TP +1; Quyền/Khoa in P +1; Kỵ in P −2, in the rest of TP −1. For tình duyên: Hồng Loan/Thiên Hỷ/Đào Hoa in TP +1 each (at most +2), and Cô Thần/Quả Tú in P −1.
- **Each đại hạn of the stage:** on P itself +1; on a TP palace with natal Hóa Lộc +1, with Hóa Kỵ −1.
- **Tuần/Triệt (approved 2026-11-29, oral tradition):** Triệt on P −1 in tiền vận only, Tuần on P −1 in trung and hậu vận only, per the saying "Triệt đáo tiền vận, Tuần đáo hậu vận". The yearly table counts both in every year.
- **Levels and reasons:** the levels are the yearly ones. A stage gets at most two reasons, strongest first; on equal weight the stage's own đại hạn facts come first. With no fact the stage says so plainly (reason `none`, level bình).
- **Wording:** frame `tuvi:frame=lifestage_<topic>_<level>` (30 drafts), shown as "<Stage> (khoảng a–b tuổi) – <level word>: <outcome>. Lý do: <fact>; <fact>." A stage whose frame is not served (drafts outside the preview) is left out, never worded by code alone. The stage lines follow the palace's generic introduction (`tuvi:palace=<P>`, still the first line: the web moves it into its glossary of the twelve palaces, so the palace view opens with the conclusion).

## 10. Concrete per-year lines
The strongest reason of a year names its situation: a love star `daohoa`, a Hóa Kỵ `ky`, a Hóa Lộc `loc`. Frame `verdict_<topic>_<level>_<situation>` is tried before `verdict_<topic>_<level>`. Drafts cover tình duyên (đào hoa, Kỵ, Lộc) and tài lộc (Lộc, Kỵ). Every tình duyên outcome speaks to both cases, "nếu đã có đôi… / nếu còn độc thân…", since the relationship status is unknown (hard check in `KnowledgeQualityTest`). Every outcome line keeps its level word, because the answer filter checks for it.

## 11. No greeting or closing flourish
The basic reading drops its `greeting` and `closing` sections (15 sections, RENDER_VERSION 4). The frames stay in the knowledge base, unused by this reading.

## 12. Scores, one conclusion, the model only words it (owner feedback 2026-11-29)
The three stage lines read the same text three times. They are replaced by one sentence per topic palace about the whole-life trajectory.
- **Score:** `Score10.of(raw) = clamp(raw + 5, 0, 10)`. 5 is the middle of bình, and the level bands land on 0–1 / 2–3 / 4–6 / 7–8 / 9–10. Overall = rounded mean of the stages. `Trend.of(scores)` names FLAT, RISING, FALLING, DIP or PEAK (`domain.verdict`).
- **Template (fallback, `TrajectoryTemplate`):** one sentence. Neighbouring stages of the same level are said once ("từ trung niên về sau"), the shape is said in words ("càng về sau càng tốt"), and each level gets its `lifestage_<topic>_<level>` clause. At most one "vì <fact>" goes with the stage it explains, and there is none when no fact scored, so the reading never says "không có sao Hóa nào".
- **Model (`PhrasingPort`, `LlmPhrasing`, free tier, one request per reading):** the prompt holds only the computed lines: stage ages, score and level, the overall score and trend, at most three chart facts, plus the draft and the level words to keep. A reply line is used only if:
  - it keeps every level word;
  - it names no star or palace of the chart outside the facts;
  - it cites no "n/10" score;
  - it passes the answer filter's content rules;
  - it is at most 450 characters.

  Otherwise that palace keeps the template. With no model reachable the template shows and the reading is not cached.
- **Dedup (`SentenceDedup`):** no sentence twice in a basic reading (the missing-frame line aside) or in a Q&A answer (in the answer filter).
- **Q&A years:**
  - The KẾT LUẬN line carries "(điểm n/10; lý do: …)" and drops the `none` reason. Rule 9 says never cite the score and never repeat a sentence (prompt v7), and the filter treats a cited "n/10" as a leak.
  - Extractive: each year opens with its outcome and at most one "vì <fact>". A year with the same outcome as the year before says "vẫn <level> như năm <year>" and drops a reason already given.
- **Render:** RENDER_VERSION 6 (a whole-life sentence gives only a fact every stage holds).

## 13. Main stars by life stage; everything approved (owner 2026-11-29)
Tuấn approved everything ("Duyệt cả"):
- **Main-star stage table:** the 19-row table plus the weak row (Thiên Cơ đắc ở Mệnh, hậu +1) is `MainStarStages`.
  - Each row cites an approved `tuvi:star=<S>:palace=<P>[:brightness=<B>]` record whose wording states the timing (e.g. Thiên Đồng miếu ở Tài Bạch "bắt đầu từ ít mà càng về sau càng sung túc": tiền −1, hậu +2).
  - Only the main stars of the topic's own palace count.
  - A row with a brightness applies to that brightness. A row without one applies only when the chart gives no brightness: every listed star-palace pair has a record for all five brightnesses, so the reading shows the generic record only then.
  - Main stars together move a stage by at most ±2. The reason code is `main_star_stage`, and its fact reads "<sao> <độ sáng> ở cung <P> (<the record's timing claim>)".
- **Drafts:** every drafted line (`verdict_*`, `lifestage_*` frames, 5 `star-minor` records) is now `approved`.
- **Tuần/Triệt by stage (§9):** approved and recorded as oral tradition in `knowledge/tuvi/README.md`.
- **Render:** RENDER_VERSION 7.

## 14. Life stages by name, "có thể gặp hạn" by weight (owner feedback 2026-12-02)
Tuấn found "31–37 tuổi sẽ thế này" stiff. The life conclusion now speaks of life stages, never of age spans.
- **Stage names:** the §9 stages keep their boundaries (đại hạn midpoint before 31, before 51, the rest) and are called **tuổi trẻ**, **trung niên**, **về già**. Neighbouring stages said together: "từ tuổi trẻ đến trung niên", "từ trung niên về sau". No age or age span appears in the template, in the facts given to the model or in a đại hạn fact ("đại hạn lúc trung niên đi qua cung …"); Tuần/Triệt facts read "nặng ở tuổi trẻ" / "nặng từ trung niên".
- **Hạn (`domain.verdict.Han`, from the stage's 0–10 score):** 4–10 (bình or better) no hạn, nothing is said about one; 3 (raw −2, trắc trở) **nhẹ**; 2 (raw −3, trắc trở) **trung bình**; 0–1 (raw ≤ −4, nhiều trắc trở) **khá nặng** (owner 2026-12-02: "hạn nặng" alone stays a fear phrase in `SafetyLexicon.FEAR`). Always said as a possibility: "trung niên có thể gặp hạn trung bình, <outcome clause>". Neighbouring stages are grouped by level and hạn, so two trắc trở stages of different weight are said apart.
- **Heavy hạn:** after the conclusion (template or model wording) the reading adds the topic's approved sentence `tuvi:frame=lifestage_<topic>_vuot_han` ("Nếu vượt qua được thì …"), verbatim, only when some stage is khá nặng and the frame is served. The model never writes it.
- **Model guard (`LlmPhrasing`):** must keep each stage's hạn phrase ("hạn khá nặng") or, without a hạn, its level word; must not say a hạn weight no stage has (nor "gặp hạn" when none has one), nor "vượt qua"; must cite no age ("56 tuổi", "36–55"). Prompt: name stages tuổi trẻ / trung niên / về già, "có thể gặp hạn" with the exact weight, never write the way past a hạn.
- **Render:** RENDER_VERSION 9.

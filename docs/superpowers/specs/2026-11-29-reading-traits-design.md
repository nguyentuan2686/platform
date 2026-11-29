# Basic reading: a scored personality summary and less repetition

Date: 2026-11-29. Status: approved by the owner (decisions in section 8). The LLM phrasing in section 3a follows the shared "scores → LLM, template fallback" convention.

## Problem

The owner sees two problems in the basic tử vi reading (`ReadingPlan.basic`):

1. **It repeats itself.** Each palace concatenates one KB record per major star, per tứ hóa and per Tuần/Triệt. Every record has the same shape: a fact, then an advice tail ("…, con sẽ…", "… sẽ bền"). A reading has about 35 such tails. Two kinds of explanation recur: the "mượn sao cung đối diện" explanation for palaces without a major star, and the Tuần/Triệt "chín muộn" idea. A simulation on three fixture charts gives the numbers; the notes are kept outside the repo.
2. **It never states a conclusion about the person.**
   - Mệnh is the generic intro plus one line per star.
   - Mệnh vô chính diệu gives only the generic "mượn Thiên Di" line.
   - Mệnh nạp âm, the thing every Vietnamese tuổi page shows first, is absent.

The rule is the same as the yearly verdict's (spec `2026-11-29-qa-yearly-verdict-design.md`): the conclusion is **computed in the domain** from chart facts and an owner-approved table. Its words come only from owner-approved records. Code never words a trait on its own.

**Dependency:** this builds on `feat/qa-per-year-answers`, which is not merged yet. That branch provides `Section.stages`, the `Line.intro` flag, no greeting or closing, `RENDER_VERSION` 4, and `knowledge.serve-drafts`. The implementation branch starts from that branch, or from main once it lands.

## 1. Trait tags and weights

A **trait tag** is either a strength (S) or a weakness (W). Each tag has:
- one approved phrase, frame `tuvi:frame=trait_<tag>`;
- for a weakness, one advice phrase, frame `tuvi:frame=trait_advice_<tag>`.

**Opposing pairs:** diem_tinh ↔ nong_tinh, quyet_doan ↔ do_du, hoa_nha ↔ khep_kin, ben_bi ↔ thay_doi, linh_hoat ↔ co_chap, chu_dao ↔ lieu_linh, nhiet_tinh ↔ an_phan.

The tag list, the source table and the 30 nạp âm lines are drafted for the owner in `.superpowers/reading-traits/kb-draft.md`. The tables live in code (`domain/TraitTable.java`), as `YearlyVerdict`'s point table does, so tests pin them.

| Source (chart fact) | Contributes |
|---|---|
| **Mệnh nạp âm** (30), from the lunar birth year | its 2 S tags + 1 W tag, **2** points each |
| **Chính tinh at Mệnh** (14), each star present | its S tags + W tag, **3** points each |
| Brightness of that star | Miếu/Vượng: its S +1. Đắc: no change. Bình: its S −1. Hãm: its S −1 and its W +1. Unknown brightness counts as Đắc. |
| **Mệnh vô chính diệu** | the major stars of **Thiên Di** (borrowed) at **2** points each, brightness rule as above, plus linh_hoat +2 |
| **Thân palace** ≠ Mệnh | its major stars' tags at **1** point each, no brightness rule. Thân cư Mệnh: each Mệnh star's S tags +1. |
| **Tứ hóa at Mệnh** (natal, on any star in Mệnh) | Lộc: hoa_nha +2. Quyền: co_uy +2 and doc_doan +1. Khoa: sau_sac +2 and ne_nep +1. Kỵ: hay_lo +3. |
| **Tuần or Triệt at Mệnh** | chin_muon +2 (once, even when both), and every star S tag −1. This follows the usual reading that Tuần/Triệt mute the stars they cover. |

The Thân-palace and borrowed stars are placed by chart structure only. The traits they bring are still the approved table's.

## 2. Scoring and choice (`TraitSummary.of(chart)`, domain, pure)

1. Add up every source's points per tag, keeping each tag's list of contributors as `(source, points)`.
2. **Opposing pair:**
   - When both tags of a pair score above 0, the higher one keeps `score − other` and the other drops.
   - When the scores are equal, both drop, so the summary never claims "điềm tĩnh" and "nóng tính" together.
3. **Choice:**
   - The top **2** S tags with score ≥ 2, and the top **1** W tag with score ≥ 2.
   - A tie is broken first by the tag's strongest contributor, ranked chính tinh Mệnh > tứ hóa > nạp âm > borrowed Thiên Di > Thân > Tuần/Triệt.
   - If still tied, the table order breaks it.
4. **Thin results:**
   - Only one S qualifies: the one-strength template is used.
   - No W qualifies: the no-weakness template is used.
   - No S and no W: there is no summary. The section is simply what it is today, honestly with no conclusion.

   Nạp âm alone gives 2+2+2 points, so the last case needs an opposing pair to cancel. Tests pin it.
5. **Reasons:** the contributors of the chosen tags are merged and ranked by points, and at most **3** distinct sources are kept. Each reason is a code-formatted chart fact, as `YearlyVerdict.Reason.factVi` is:
   - "mệnh Sơn Đầu Hỏa (lửa trên núi)";
   - "Thất Sát miếu ở Mệnh";
   - "Mệnh có Hóa Quyền";
   - "Mệnh không chính tinh, mượn Liêm Trinh, Phá Quân ở Thiên Di";
   - "Thân cư Quan Lộc có Vũ Khúc";
   - "Mệnh gặp Tuần".

**Nạp âm source:** reading-tuvi computes it from `Chart.lunarBirthYear` with the existing `NapAm` table. That table moves from `domain.number` to `domain` so both readings share it; `NapAm` gains the ASCII key and the image gloss. chart-svc already returns the lunar year, which is set by the Tết boundary, and `yearCanChi`. **No chart-svc change is needed.** `ChartMapper` additionally checks that `NapAm.canChi(lunar.year)` matches `yearCanChi.nameVi`, and logs a warning on a mismatch. It never fails the reading.

## 3. Wording

Templates are frames, drafted and owner-reviewed. `{s1}`, `{s2}`, `{w}` and `{advice}` are trait phrases; `{reasons}` is the joined reason list ("a, b và c").

| Frame | Draft |
|---|---|
| `trait_summary` | Tóm lại, con là người {s1}, lại {s2}, nhưng dễ {w}; con nên {advice}. |
| `trait_summary_one` | Tóm lại, con là người {s1}, nhưng dễ {w}; con nên {advice}. |
| `trait_summary_nowk` | Tóm lại, con là người {s1}, lại {s2}; ta mong con giữ được những nét đó. |
| `trait_because` | Ta nói vậy vì {reasons}. |

Rendering in the Mệnh section, after the palace intro:
1. the summary line;
2. the "because" line;
3. the nạp âm line `tuvi:napam=<Key>`;
4. the sibling's life-stage lines, then the existing star, tứ hóa and Tuần/Triệt lines.

If any frame or tag phrase the summary needs is not served (a draft outside the preview), the summary and the "because" line are left out. The nạp âm line is independent of them.

**Example** (Sơn Đầu Hỏa, Thất Sát miếu at Mệnh, Hóa Quyền):
- **Points:**
  - quyet_doan 3+1 = 4, ben_bi 4 (both from Thất Sát miếu);
  - ngay_thang 2, nhiet_tinh 2 (Sơn Đầu Hỏa);
  - co_uy 2 (Quyền);
  - nong_tinh 3 + 2 = 5 (Thất Sát + Sơn Đầu Hỏa);
  - doc_doan 1.
- **Choice:** S quyet_doan and ben_bi. The tie is broken by table order. W is nong_tinh.
- **Reasons:** only the contributors of the chosen tags count, so Hóa Quyền is not named.

> Tóm lại, con là người quyết đoán, dám làm, lại bền bỉ, chịu thương chịu khó, nhưng dễ nóng tính, bốc đồng; con nên chậm lại vài nhịp trước khi đáp lời lúc đang bực.
> Ta nói vậy vì Thất Sát miếu ở Mệnh và mệnh Sơn Đầu Hỏa (lửa trên núi).

### 3a. LLM phrasing (owner decision Q1)

The summary follows the shared "computed scores → LLM phrasing, template fallback" convention. claude-llm is defining that convention for the life-stage lines, and this feature reuses its API rather than building a parallel one.

- **Input to the model:** only the chosen tags, with their approved phrases and points, and the reason facts. The model gets nothing else from the chart.
- **Output rule:** one or two sentences in Lão Thiên Cơ's voice. The model may name only the given traits and sources, must keep the "strength, nhưng weakness, nên…" order, and adds no other trait.
- **Validation:** the output is rejected when any of these holds:
  - a chosen tag's key word is missing;
  - a trait word appears that is not in the input;
  - a STYLE banned word appears;
  - the length is outside the limit.

  A rejected output gets one retry, then the section 3 template is used.
- **Fallback:** the section 3 template, whenever no provider is configured, the call fails, or validation rejects the output.
- **Still to fix with claude-llm:**
  - whether the call is made when the reading is rendered or asynchronously;
  - where the phrased text is cached (the basic reading is cached per chart and render version);
  - the cost and quota for a free reading.

  This section is updated once claude-llm's API is known.

The response shape does not change: these are ordinary `lines` of the `menh` section. The web needs no change. Styling the summary as a card is an optional follow-up. `RENDER_VERSION` goes to 5, so cached readings re-render.

## 4. Dedup across the whole reading (`ReadingService`, after lookup)

1. **Exact sentences.** Each rendered line is split into sentences. A sentence whose normalized form (lower case, collapsed spaces, no punctuation) was already shown anywhere earlier in the reading is dropped. A line left empty is dropped.
2. **Trait phrases once.** The trait phrases appear only in the summary. No other path renders them.
3. **Nothing else is cut (owner decision Q3).** Advice sentences, per-palace lines and both Tuần and Triệt lines all stay as they are. Only exact duplicate sentences are dropped (rule 1).
4. **The 12 palace intros.** These are already handled by the sibling branch: the web moves them into its glossary. No change here.

## 5. Knowledge additions

The owner approved the wording (Q5), so the new records ship as `status: approved`, gated by `KnowledgeQualityTest`.

| Key | Count | Notes |
|---|---|---|
| `tuvi:napam=<Key>` (`HaiTrungKim` … `DaiHaiThuy`) | 30 | In `KeyCatalog`; file `doctrine/napam.vi.jsonl`; topic `tinh-cach`; STYLE voice. `source_ref` `original:napam`: the source book has only the nạp âm table (juan2, 六十花甲子纳音歌) and no personality text. Owner decision Q4; `QualityRules` gets an `original:napam` exception like `original:number`. |
| `tuvi:frame=trait_<tag>` | 30 | Fragments, no final stop, at most 60 characters. Gate rule `trait_fragment`: banned words, no Hán characters, no "con"/"ta" required. |
| `tuvi:frame=trait_advice_<tag>` | 14 | One per W tag; fragment rule. |
| `tuvi:frame=trait_summary`, `trait_summary_one`, `trait_summary_nowk`, `trait_because` | 4 | Full sentences, with the placeholders `{s1} {s2} {w} {advice} {reasons}` added to the renderer's allowed list. |

## 6. Tests

- **`TraitTableTest`:** every one of the 30 nạp âm, every one of the 14 stars, and every tag has its phrase key in `KeyCatalog`. The opposing pairs are symmetric.
- **`TraitSummaryTest`** (generic fixture charts, none of the owner's):
  - golden summaries for chart-1 (vô chính diệu, borrowed Thiên Di), chart-2 (Thiên Tướng hãm) and chart-3;
  - the opposing-pair cancel, ties, Thân cư Mệnh, Tuần + Triệt, Hóa Kỵ, and the empty result;
  - the summaries differ between charts.
- **`NapAmTest`:** the existing cases, plus the key and image for all 30, and agreement with chart-svc's `yearCanChi` on the fixtures.
- **`ReadingServiceTest`:**
  - summary placement after the intro;
  - left out when a frame is not served;
  - exact-sentence dedup;
  - `RENDER_VERSION` 5.
- **`KnowledgeQualityTest`:** the `trait_fragment` rule and the `original:napam` exception.
- Coverage of `domain` and `application` stays at or above 80%.

## 7. Out of scope (possible follow-ups)

- Mệnh–Cục relation (cục sinh mệnh, mệnh khắc cục).
- Phụ tinh at Mệnh (Văn Xương, Văn Khúc, Kình Dương, Đà La…) as trait sources.
- Gender-specific lines.
- A styled summary card on the web.
- A KB-wide rewrite of the advice tails.

## 8. Owner decisions (2026-11-29)

- **Q1: scores feed the LLM.** The point table and thresholds stand as drafted.
  - The computed tags, their phrases and their sources go to the LLM, which words a natural summary (section 3a).
  - The LLM may use only the given traits and sources. It never invents and never contradicts them.
  - Without an LLM, or when its output is rejected, the template sentence of section 3 is used.
- **Q2: tag assignments are Claude's call.**
  - "Cả nể" was over-assigned. Thái Dương's weakness is now tu_ai ("muốn được ghi nhận").
  - ca_ne stays only on Thiên Tướng, Lộ Bàng Thổ and Tang Đố Mộc.
  - The three fixture charts must give different weakness tags: chart-1 tu_ai, chart-2 ca_ne, chart-3 lieu_linh. A test pins this.
- **Q3: global exact-sentence dedup only.** No advice trimming, and no Tuần/Triệt merge.
- **Q4: OK.** The nạp âm lines are original copy, `source_ref` `original:napam`.
- **Q5: OK.** The draft wording is approved. The records ship as `approved` once `KnowledgeQualityTest` is green.

## 9. The nạp âm's leading trait is always said (owner decision, 2026-11-29, after the first preview)

The first preview showed a summary ("dễ cả nể") next to a nạp âm line about a hot temper. The owner's rule: the summary never contradicts the nạp âm line.

- **Leading trait:** each nạp âm has one, the first trait its own reading line names (`TraitTable.napAmLead`, 30 entries, listed in kb-draft §D). Sơn Đầu Hỏa's is nóng tính.
- **Always kept:** the lead is said whatever its score, and it is never cancelled.
- **A star trait opposite to the lead:** when the opposite tag gets 2 or more points from sources other than the nạp âm, it becomes a contrast, said as "bề ngoài con <star side> nhưng trong lòng <nạp âm side>". Below 2 points it is dropped.
- **Slots per case:**

  | Case | Strengths | Weakness | Advice |
  |---|---|---|---|
  | Contrast | at most one more | none (the pair holds one) | the weakness of the pair |
  | Strength lead | the lead plus the top strength | the top weakness | that weakness's |
  | Weakness lead | the top two strengths | the top other weakness | the lead's |

  Other opposing pairs still cancel as in §2.
- **Reasons:** the nạp âm fact is always among the at most 3 reasons; it replaces the weakest one if needed.
- **Templates:** they now take `{s}`, one or two strengths joined as "a, lại b". `trait_summary_one` is replaced. New templates:
  - `trait_lead_w`, `trait_lead_w_nowk`, `trait_lead_w_only`, `trait_lead_w_only_w`: "Tóm lại, con dễ {lead} nhưng là người {s}; con cũng dễ {w}. Con nên {advice}.";
  - `trait_contrast_sw[_only]`, `trait_contrast_ws[_only]`: "Tóm lại, bề ngoài con {o} nhưng trong lòng dễ {i}…".
- **LLM:** the phrasing item's first fact is "nét chính của mệnh nạp âm, phải giữ: <phrase>". `mustSay` holds the head word of the lead and of the contrast, so a wording that drops the nạp âm trait is rejected and the template shows.
- **Example** (1994, Sơn Đầu Hỏa, Thiên Tướng đắc at Mệnh): "Tóm lại, con dễ nóng tính, bốc đồng nhưng là người nề nếp, giữ chữ tín, lại nhân hậu, hay giúp người; con cũng dễ cả nể, nhận việc quá sức. Con nên chậm lại vài nhịp trước khi đáp lời lúc đang bực."

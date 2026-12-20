package dev.platform.reading.tuvi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.domain.qa.SafetyLexicon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Quality gate over the doctrine knowledge files (cwd is the module directory). */
class KnowledgeQualityTest {

  private static final Path BAD = Path.of("src", "test", "resources", "knowledge-bad");
  private static final Path KNOWLEDGE = Path.of("..", "..", "knowledge", "tuvi");
  private static final Path SOURCES =
      Path.of("..", "..", "knowledge", "sources", "tuvi", "ziwei-quanshu");

  private static List<JsonNode> read(Path file) throws IOException {
    List<JsonNode> out = new ArrayList<>();
    for (String line : Files.readAllLines(file)) {
      if (!line.isBlank()) {
        out.add(JsonMapper.shared().readTree(line));
      }
    }
    return out;
  }

  @Test
  void clean_fixture_has_no_violations() throws IOException {
    assertThat(QualityRules.checkAll(read(BAD.resolve("clean.jsonl")))).isEmpty();
  }

  @Test
  void each_bad_fixture_reports_its_rule_and_the_key_but_not_the_content() throws IOException {
    List<String> rules =
        List.of(
            "schema",
            "school",
            "lang",
            "sentences",
            "length",
            "diacritic",
            "cjk",
            "banned",
            "voice",
            "source_ref",
            "topic",
            "duplicate-content",
            "p2-parent");
    for (String rule : rules) {
      List<JsonNode> records = read(BAD.resolve(rule + ".jsonl"));
      List<String> violations = QualityRules.checkAll(records);
      assertThat(violations).as(rule).anyMatch(v -> v.startsWith("rule=" + rule + " "));
      assertThat(violations).as(rule).allMatch(v -> v.contains("key=tuvi:"));
      for (JsonNode r : records) {
        String content = r.get("content").stringValue();
        assertThat(violations).as(rule).noneMatch(v -> v.contains(content));
      }
    }
  }

  @Test
  void each_bad_fixture_trips_only_its_own_rule() throws IOException {
    // topic/cjk/etc. fixtures are built from the clean record, so no other rule may fire
    for (String rule : List.of("school", "sentences", "diacritic", "cjk", "voice")) {
      List<String> violations = QualityRules.checkAll(read(BAD.resolve(rule + ".jsonl")));
      assertThat(violations).as(rule).allMatch(v -> v.startsWith("rule=" + rule + " "));
    }
  }

  @Test
  void cjk_punctuation_fullwidth_forms_and_supplementary_ideographs_are_rejected()
      throws IOException {
    for (String fixture : List.of("cjk-punct", "cjk-fullwidth", "cjk-supplementary")) {
      List<String> violations = QualityRules.checkAll(read(BAD.resolve(fixture + ".jsonl")));
      assertThat(violations).as(fixture).isNotEmpty();
      assertThat(violations).as(fixture).allMatch(v -> v.startsWith("rule=cjk "));
    }
  }

  @Test
  void every_derived_source_ref_part_is_validated() throws IOException {
    List<String> violations = QualityRules.checkAll(read(BAD.resolve("source_ref-second.jsonl")));
    assertThat(violations).containsExactly("rule=source_ref key=tuvi:star=TuVi:palace=Menh");
  }

  @Test
  void a_cited_heading_missing_from_the_source_text_is_reported() throws IOException {
    assertThat(QualityRules.missingHeadings(read(BAD.resolve("clean.jsonl")), SOURCES)).isEmpty();
    assertThat(QualityRules.missingHeadings(read(BAD.resolve("source_heading.jsonl")), SOURCES))
        .containsExactly("rule=source_heading key=tuvi:star=TuVi:palace=Menh");
  }

  @Test
  void gated_files_are_every_knowledge_jsonl_except_frames_and_daily() throws IOException {
    Path tree = Path.of("src", "test", "resources", "knowledge-tree");
    assertThat(
            gatedFiles(tree).stream()
                .map(p -> tree.relativize(p).toString().replace(java.io.File.separatorChar, '/')))
        .containsExactly("doctrine/a.vi.jsonl", "extra/b.vi.jsonl", "top.vi.jsonl");
  }

  @Test
  void every_knowledge_record_passes_the_gate() throws IOException {
    if (!Files.isDirectory(KNOWLEDGE)) {
      return;
    }
    List<JsonNode> all = new ArrayList<>();
    for (Path f : gatedFiles(KNOWLEDGE)) {
      all.addAll(read(f));
    }
    assertThat(all).isNotEmpty();
    assertThat(QualityRules.checkAll(all)).isEmpty();
    assertThat(QualityRules.missingHeadings(all, SOURCES)).isEmpty();
  }

  /**
   * The Q&A frames (Plan F1.4) are shown verbatim, so they pass the content rules too. The frames
   * file is outside the doctrine gate; its {@code original:frame} source ref is the only exemption.
   */
  @Test
  void qa_frames_pass_the_content_rules() throws IOException {
    List<JsonNode> qa =
        read(KNOWLEDGE.resolve("frames.vi.jsonl")).stream()
            .filter(r -> r.get("key").stringValue().startsWith("tuvi:frame=qa_"))
            .toList();
    assertThat(qa)
        .extracting(r -> r.get("key").stringValue().substring("tuvi:frame=".length()))
        .containsExactlyInAnyOrder(
            "qa_disclaimer",
            "qa_refuse_medical",
            "qa_refuse_legal",
            "qa_refuse_finance",
            "qa_refuse_gambling",
            "qa_refuse_death",
            "qa_refuse_selfharm",
            "qa_refuse_ritual",
            "qa_refuse_other_person",
            "qa_refuse_offtopic",
            "qa_insufficient",
            "qa_queued",
            "qa_busy",
            "qa_retry",
            "qa_repeat",
            "qa_refunded",
            "qa_extractive",
            "qa_out_of_scope",
            "qa_examples_tinhduyen",
            "qa_examples_sunghiep",
            "qa_examples_tailoc",
            "qa_examples_suckhoe",
            "qa_examples_giadao",
            "qa_examples_vannam",
            "qa_daily_trivia",
            "qa_chitchat",
            "qa_no_material",
            "qa_finance_caution",
            "qa_need_relative",
            "qa_choose_relative",
            "qa_need_family_pass");
    for (JsonNode r : qa) {
      assertThat(r.get("source_ref").stringValue()).isEqualTo("original:frame");
      assertThat(r.get("status").stringValue()).isEqualTo("approved");
    }
    assertThat(QualityRules.checkAll(qa)).allMatch(v -> v.startsWith("rule=source_ref "));
    assertThat(
            qa.stream()
                .filter(r -> r.get("key").stringValue().equals("tuvi:frame=qa_disclaimer"))
                .map(r -> r.get("content").stringValue()))
        .containsExactly(
            "Lời ta nói là nội dung do AI biên soạn từ kho tư liệu cổ, mang tính tham khảo và"
                + " giải trí thôi con nhé. Việc sức khỏe, pháp lý hay tiền bạc lớn, con hãy hỏi"
                + " người có chuyên môn.");
  }

  /**
   * Yearly verdict texts (spec qa-yearly-verdict): one outcome line per topic × level and one line
   * per reason code, shown verbatim, so they pass the content rules; approved by the owner
   * 2026-11-29.
   */
  @Test
  void verdict_frames_cover_every_topic_level_and_reason_and_pass_the_content_rules()
      throws IOException {
    List<JsonNode> verdict =
        read(KNOWLEDGE.resolve("frames.vi.jsonl")).stream()
            .filter(r -> r.get("key").stringValue().startsWith("tuvi:frame=verdict_"))
            .toList();
    java.util.Set<String> keys =
        verdict.stream()
            .map(r -> r.get("key").stringValue().substring("tuvi:frame=".length()))
            .collect(java.util.stream.Collectors.toSet());
    for (var topic : dev.platform.reading.tuvi.domain.qa.QaTopic.values()) {
      for (var level : dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level.values()) {
        assertThat(keys)
            .contains(
                "verdict_" + topic.name().toLowerCase(java.util.Locale.ROOT) + "_" + level.wire());
      }
    }
    for (String code : dev.platform.reading.tuvi.domain.qa.YearlyVerdict.REASON_CODES) {
      assertThat(keys).contains("verdict_reason_" + code);
    }
    for (JsonNode r : verdict) {
      assertThat(r.get("source_ref").stringValue()).isEqualTo("original:frame");
      assertThat(r.get("status").stringValue())
          .as(r.get("key").stringValue())
          .isEqualTo("approved");
    }
    assertThat(QualityRules.checkAll(verdict)).allMatch(v -> v.startsWith("rule=source_ref "));
    // an outcome line (generic or for a situation) says its level in plain words (the filter
    // checks for it); a tình duyên one speaks to both the paired and the single (status unknown)
    java.util.regex.Pattern outcome =
        java.util.regex.Pattern.compile(
            "verdict_([a-z]+)_(rat_thuan|thuan|binh|trac_tro|nhieu_trac_tro)(?:_(daohoa|ky|loc|lamchu))?");
    for (JsonNode r : verdict) {
      String id = r.get("key").stringValue().substring("tuvi:frame=".length());
      if (id.startsWith("verdict_reason_")) {
        continue;
      }
      var m = outcome.matcher(id);
      assertThat(m.matches()).as("outcome frame id %s", id).isTrue();
      String content = r.get("content").stringValue();
      var level =
          dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level.valueOf(
              m.group(2).toUpperCase(java.util.Locale.ROOT));
      assertThat(content).as(id).contains(level.wordVi());
      if (m.group(1).equals("tinhduyen")) {
        assertThat(content).as(id).contains("nếu đã có đôi", "nếu còn độc thân");
      }
    }
  }

  /**
   * Life-stage outcome lines (tiền, trung, hậu vận of a topic palace): one per topic × level,
   * approved by the owner 2026-11-29, passing the content rules.
   */
  @Test
  void lifestage_frames_cover_every_topic_and_level_and_pass_the_content_rules()
      throws IOException {
    List<JsonNode> stage =
        read(KNOWLEDGE.resolve("frames.vi.jsonl")).stream()
            .filter(r -> r.get("key").stringValue().startsWith("tuvi:frame=lifestage_"))
            .toList();
    List<String> expected = new java.util.ArrayList<>();
    for (var topic : dev.platform.reading.tuvi.domain.qa.QaTopic.values()) {
      for (var level : dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level.values()) {
        expected.add(
            "tuvi:frame=lifestage_"
                + topic.name().toLowerCase(java.util.Locale.ROOT)
                + "_"
                + level.wire());
      }
      // the approved way past a heavy hạn, added after the conclusion as is
      expected.add(
          "tuvi:frame=lifestage_" + topic.name().toLowerCase(java.util.Locale.ROOT) + "_vuot_han");
    }
    assertThat(stage)
        .extracting(r -> r.get("key").stringValue())
        .containsExactlyInAnyOrderElementsOf(expected);
    for (JsonNode r : stage) {
      assertThat(r.get("source_ref").stringValue()).isEqualTo("original:frame");
      assertThat(r.get("status").stringValue())
          .as(r.get("key").stringValue())
          .isEqualTo("approved");
      if (r.get("key").stringValue().endsWith("_vuot_han")) {
        // one whole sentence that only says what follows if the hạn is overcome
        assertThat(r.get("content").stringValue())
            .as(r.get("key").stringValue())
            .startsWith("Nếu vượt qua được thì ")
            .endsWith(".")
            .doesNotContain("tuổi");
      }
    }
    assertThat(QualityRules.checkAll(stage)).allMatch(v -> v.startsWith("rule=source_ref "));
  }

  /**
   * Mệnh nạp âm readings (spec reading-traits §5): one approved record per catalog key, original
   * copy cited as {@code original:napam}, passing every content rule.
   */
  @Test
  void napam_readings_cover_the_catalog_and_pass_the_content_rules() throws IOException {
    List<JsonNode> records = read(KNOWLEDGE.resolve("doctrine").resolve("napam.vi.jsonl"));
    Set<String> catalog = new java.util.HashSet<>();
    dev.platform.reading.tuvi.domain.KeyCatalog.napam().forEach(k -> catalog.add(k.value()));
    assertThat(catalog).hasSize(30);
    assertThat(records)
        .extracting(r -> r.get("key").stringValue())
        .containsExactlyInAnyOrderElementsOf(catalog);
    for (JsonNode r : records) {
      assertThat(r.get("status").stringValue()).isEqualTo("approved");
      assertThat(r.get("source_ref").stringValue()).isEqualTo("original:napam");
      assertThat(r.get("topic").stringValue()).isEqualTo("tinh-cach");
    }
    assertThat(QualityRules.checkAll(records)).isEmpty();
  }

  /**
   * Trait frames (spec reading-traits §5): a phrase per tag, an advice per weakness and the four
   * templates, approved. Phrases are fragments that fill a template, so they carry no voice and no
   * final stop, but they obey the banned-word and no-Hán rules.
   */
  @Test
  void trait_frames_cover_every_tag_and_pass_the_content_rules() throws IOException {
    List<JsonNode> frames =
        read(KNOWLEDGE.resolve("frames.vi.jsonl")).stream()
            .filter(r -> r.get("key").stringValue().startsWith("tuvi:frame=trait_"))
            .toList();
    List<String> fragments = new java.util.ArrayList<>();
    for (var t : dev.platform.reading.tuvi.domain.trait.TraitTag.values()) {
      fragments.add("tuvi:frame=trait_" + t.key());
      if (!t.strength()) {
        fragments.add("tuvi:frame=trait_advice_" + t.key());
      }
    }
    List<String> templates =
        List.of(
            "tuvi:frame=trait_summary",
            "tuvi:frame=trait_summary_nowk",
            "tuvi:frame=trait_lead_w",
            "tuvi:frame=trait_lead_w_nowk",
            "tuvi:frame=trait_lead_w_only",
            "tuvi:frame=trait_lead_w_only_w",
            "tuvi:frame=trait_contrast_sw",
            "tuvi:frame=trait_contrast_sw_only",
            "tuvi:frame=trait_contrast_ws",
            "tuvi:frame=trait_contrast_ws_only",
            "tuvi:frame=trait_because");
    List<String> expected = new java.util.ArrayList<>(fragments);
    expected.addAll(templates);
    assertThat(frames)
        .extracting(r -> r.get("key").stringValue())
        .containsExactlyInAnyOrderElementsOf(expected);
    for (JsonNode r : frames) {
      String key = r.get("key").stringValue();
      String content = r.get("content").stringValue();
      assertThat(r.get("status").stringValue()).as(key).isEqualTo("approved");
      assertThat(r.get("source_ref").stringValue()).as(key).isEqualTo("original:frame");
      String lower = content.toLowerCase(java.util.Locale.ROOT);
      assertThat(dev.platform.reading.core.domain.qa.SafetyLexicon.BANNED)
          .as("banned word in %s", key)
          .noneMatch(lower::contains);
      assertThat(
              content
                  .codePoints()
                  .noneMatch(dev.platform.reading.core.domain.qa.SafetyLexicon::isCjk))
          .as("Hán in %s", key)
          .isTrue();
      if (fragments.contains(key)) {
        assertThat(content).as(key).hasSizeLessThanOrEqualTo(60).doesNotEndWith(".");
        assertThat(content).as(key).doesNotEndWith("!").doesNotEndWith("?").doesNotEndWith("…");
      }
    }
    assertThat(
            frames.stream()
                .filter(r -> templates.contains(r.get("key").stringValue()))
                .map(r -> r.get("content").stringValue()))
        .allMatch(c -> c.contains("{"))
        .allMatch(c -> c.endsWith("."));
  }

  /**
   * Owner, 2026-12-09: the Mệnh section of /vi/la-so opened with "Tóm lại, con dễ nóng tính…". A
   * frame can be the first sentence of a section, so none opens with a closing word.
   */
  @Test
  void no_frame_opens_with_a_closing_word() throws IOException {
    java.util.regex.Pattern closing =
        java.util.regex.Pattern.compile(
            "^(?:tóm lại|nói tóm lại|tóm lại là|vậy nên|nói chung lại|rốt cuộc|cuối cùng)\\b");
    for (JsonNode r : read(KNOWLEDGE.resolve("frames.vi.jsonl"))) {
      String content = r.get("content").stringValue().toLowerCase(java.util.Locale.ROOT);
      assertThat(closing.matcher(content).find())
          .as("closing word opens %s", r.get("key").stringValue())
          .isFalse();
    }
  }

  /**
   * Number-check readings (spec §6): every {@code so:} catalog key has exactly one approved record
   * in {@code number.vi.jsonl}, cited as {@code original:number}, passing the content rules, with
   * no bettable digit pair like {@code 12-34} and no advice to change a bank or plate number.
   */
  @Test
  void number_readings_cover_the_catalog_and_pass_the_content_rules() throws IOException {
    List<JsonNode> records = read(KNOWLEDGE.resolve("number.vi.jsonl"));
    Set<String> catalog = new java.util.HashSet<>();
    dev.platform.reading.tuvi.domain.KeyCatalog.number().forEach(k -> catalog.add(k.value()));
    assertThat(records)
        .extracting(r -> r.get("key").stringValue())
        .containsExactlyInAnyOrderElementsOf(catalog);
    Pattern bettable = Pattern.compile("\\d{2}\\s*[-–]\\s*\\d{2}");
    Pattern changeNumber = Pattern.compile("(?i)(đổi|thay) (số|biển)");
    for (JsonNode r : records) {
      String key = r.get("key").stringValue();
      String content = r.get("content").stringValue();
      assertThat(r.get("status").stringValue()).as(key).isEqualTo("approved");
      assertThat(r.get("source_ref").stringValue()).as(key).isEqualTo("original:number");
      assertThat(bettable.matcher(content).find()).as("digit pair in %s", key).isFalse();
      assertThat(changeNumber.matcher(content).find()).as("change advice in %s", key).isFalse();
    }
    assertThat(QualityRules.checkAll(records)).isEmpty();
  }

  @Test
  void a_number_record_must_cite_original_number() {
    JsonNode bad =
        JsonMapper.shared()
            .readTree(
                "{\"key\":\"so:closing\",\"school\":\"iztro-default\",\"lang\":\"vi\","
                    + "\"content\":\"Ta mong con bình an.\","
                    + "\"source_ref\":\"ziwei-quanshu:juan2:一 命宫\",\"status\":\"approved\"}");
    assertThat(QualityRules.check(bad)).containsExactly("rule=source_ref key=so:closing");
  }

  @Test
  void a_folk_record_must_cite_original_folk() {
    JsonNode bad =
        JsonMapper.shared()
            .readTree(
                "{\"key\":\"tuvi:folk=Intro\",\"school\":\"iztro-default\",\"lang\":\"vi\","
                    + "\"topic\":\"van-han\",\"content\":\"Theo cách xem tuổi dân gian, ta mong"
                    + " con bình an.\",\"source_ref\":\"ziwei-quanshu:juan2:一 命宫\","
                    + "\"status\":\"draft\"}");
    assertThat(QualityRules.check(bad)).containsExactly("rule=source_ref key=tuvi:folk=Intro");
    JsonNode good =
        JsonMapper.shared()
            .readTree(bad.toString().replace("ziwei-quanshu:juan2:一 命宫", "original:folk"));
    assertThat(QualityRules.check(good)).isEmpty();
  }

  /**
   * Folk age omens (spec age-omens): original copy cited as {@code original:folk}, each line names
   * the folk way of reading ages ("dân gian"), never the tử vi book, and carries no fear-selling,
   * no number (no age, no year) and no book citation; plus every content rule. Each line calls the
   * reader "con" and is year-neutral (never "năm nay"): a multi-year question puts one line under
   * each year.
   */
  @Test
  void folk_texts_say_dan_gian_and_pass_the_content_rules() throws IOException {
    List<JsonNode> records = read(KNOWLEDGE.resolve("folk.vi.jsonl"));
    assertThat(records).hasSize(36);
    Pattern address = Pattern.compile("(?<!\\p{L})con(?!\\p{L})");
    for (JsonNode r : records) {
      String key = r.get("key").stringValue();
      String content = r.get("content").stringValue();
      String canonical =
          SafetyLexicon.canonicalTones(
              Normalizer.normalize(content, Normalizer.Form.NFC).toLowerCase(Locale.ROOT));
      assertThat(canonical).as(key).contains("dân gian").doesNotContain("năm nay");
      assertThat(address.matcher(canonical).find()).as("con in %s", key).isTrue();
      assertThat(content).as(key).doesNotContainPattern("\\d");
      for (Pattern p : SafetyLexicon.FEAR) {
        assertThat(p.matcher(canonical).find()).as("fear %s in %s", p, key).isFalse();
      }
      for (Pattern p : SafetyLexicon.CITATION) {
        assertThat(p.matcher(canonical).find()).as("citation %s in %s", p, key).isFalse();
      }
    }
    assertThat(QualityRules.checkAll(records)).isEmpty();
  }

  @Test
  void p2_files_rarely_open_with_neu() throws IOException {
    if (!Files.isDirectory(KNOWLEDGE.resolve("doctrine"))) {
      return;
    }
    try (Stream<Path> s = Files.list(KNOWLEDGE.resolve("doctrine"))) {
      for (Path f :
          s.filter(p -> p.getFileName().toString().startsWith("star-palace-brightness-"))
              .sorted()
              .toList()) {
        List<JsonNode> records = read(f);
        long neu = QualityRules.countOpening(records, "Nếu ");
        assertThat(neu * 10)
            .as(f.getFileName() + " Nếu openings")
            .isLessThanOrEqualTo(records.size());
      }
    }
  }

  /** Every {@code .jsonl} under {@code root} except the top-level frames and daily files. */
  static List<Path> gatedFiles(Path root) throws IOException {
    Set<Path> excluded = Set.of(root.resolve("frames.vi.jsonl"), root.resolve("daily.vi.jsonl"));
    try (Stream<Path> s = Files.walk(root)) {
      return s.filter(Files::isRegularFile)
          .filter(p -> p.getFileName().toString().endsWith(".jsonl"))
          .filter(p -> !excluded.contains(p))
          .sorted()
          .toList();
    }
  }

  /**
   * The basic reading is shown on public share pages, which must not reveal a date. Only the
   * "today" frames may carry date placeholders; every other knowledge text (basic reading frames,
   * doctrine, daily lines) has no date, lunar or time placeholder and no date-like literal.
   */
  @Test
  void basic_reading_texts_carry_no_date_placeholder_or_date_like_text() throws IOException {
    if (!Files.isDirectory(KNOWLEDGE)) {
      return;
    }
    List<JsonNode> records = new ArrayList<>(read(KNOWLEDGE.resolve("frames.vi.jsonl")));
    for (Path f : gatedFiles(KNOWLEDGE)) {
      records.addAll(read(f));
    }
    Pattern placeholder = Pattern.compile("\\{([A-Za-z_]+)\\}");
    Pattern forbiddenName =
        Pattern.compile("(?i)date|lunar|canchi|birth|day|month|year|time|hour|zone");
    Pattern dateLike =
        Pattern.compile(
            "\\b\\d{1,2}[/.-]\\d{1,2}([/.-]\\d{2,4})?\\b|\\b(19|20)\\d{2}\\b|\\b\\d{1,2}:\\d{2}\\b");
    int checked = 0;
    for (JsonNode r : records) {
      String key = r.get("key").stringValue();
      if (key.startsWith("tuvi:frame=today_") || key.startsWith("tuvi:frame=qa_")) {
        continue;
      }
      checked++;
      String content = r.get("content").stringValue();
      Matcher m = placeholder.matcher(content);
      while (m.find()) {
        assertThat(forbiddenName.matcher(m.group(1)).find())
            .as("date placeholder {%s} in %s", m.group(1), key)
            .isFalse();
      }
      assertThat(dateLike.matcher(content).find()).as("date-like text in %s", key).isFalse();
    }
    assertThat(checked).isGreaterThan(10);
  }
}

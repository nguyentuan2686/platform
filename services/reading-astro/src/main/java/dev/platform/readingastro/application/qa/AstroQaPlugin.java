package dev.platform.readingastro.application.qa;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.site.QaSitePlugin;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.QuestionGuard;
import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.Sentinel;
import dev.platform.reading.core.domain.qa.SmallTalk;
import dev.platform.reading.core.domain.qa.Turn;
import dev.platform.readingastro.application.ReadingService.Knowledge;
import dev.platform.readingastro.application.ReadingSources.Charts;
import dev.platform.readingastro.application.ReadingSources.Profiles;
import dev.platform.readingastro.domain.AstroFacts;
import dev.platform.readingastro.domain.AstroFacts.Natal;
import dev.platform.readingastro.domain.AstroFacts.Transits;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Grounds display text in chart facts and approved, locally stored interpretations. */
public final class AstroQaPlugin implements QaSitePlugin<AstroQaPlugin.Facts> {
  private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final String PERSONA =
      """
      Bạn là Người Giữ Sao. Lời luận xưng ta và gọi người đọc là bạn. Chọn đúng một mã bằng chứng
      trong danh sách hợp lệ cho chủ đề. Chỉ trả mã như E1, hoặc KHONG_DU_TU_LIEU nếu không có mục
      phù hợp. Văn bản hiển thị được dựng từ dữ kiện và lời luận đã duyệt.
      """;
  private static final String MISSING =
      "Ta chưa có đủ tư liệu đã duyệt cho phần này của bản đồ sao của bạn.";
  private static final String UNKNOWN_TIME =
      "Ta chưa có giờ sinh của bạn nên chưa thể luận nhà hoặc các góc của bản đồ sao.";
  private static final String UNCERTAIN_MOON =
      "Ta chưa xác định chắc chắn cung Mặt Trăng của bạn theo dữ kiện giờ sinh hiện có.";
  private static final Set<String> TOPICS =
      Set.of("TinhCach", "TinhDuyen", "SuNghiep", "TaiLoc", "SucKhoe", "GiaDao", "VanNam");
  private static final List<String> VI_SIGNS =
      List.of(
          "Bạch Dương",
          "Kim Ngưu",
          "Song Tử",
          "Cự Giải",
          "Sư Tử",
          "Xử Nữ",
          "Thiên Bình",
          "Bọ Cạp",
          "Nhân Mã",
          "Ma Kết",
          "Bảo Bình",
          "Song Ngư");
  private static final Map<String, String> VI_POINTS =
      Map.ofEntries(
          Map.entry("Sun", "Mặt Trời"),
          Map.entry("Moon", "Mặt Trăng"),
          Map.entry("Mercury", "Sao Thủy"),
          Map.entry("Venus", "Sao Kim"),
          Map.entry("Mars", "Sao Hỏa"),
          Map.entry("Jupiter", "Sao Mộc"),
          Map.entry("Saturn", "Sao Thổ"),
          Map.entry("Uranus", "Sao Thiên Vương"),
          Map.entry("Neptune", "Sao Hải Vương"),
          Map.entry("NorthNode", "Nút Bắc"),
          Map.entry("Asc", "Cung Mọc"),
          Map.entry("MC", "Thiên Đỉnh"));
  private static final Map<String, String> VI_ASPECTS =
      Map.of(
          "conjunction",
          "góc đồng vị",
          "opposition",
          "góc đối đỉnh",
          "trine",
          "góc tam hợp",
          "square",
          "góc vuông",
          "sextile",
          "góc lục hợp");
  private static final Pattern FORBIDDEN_POINTS = words("pluto|chiron|diem vuong");
  private static final Pattern OFF_TOPIC =
      words(
          "viet (?:cho toi |mot )?(?:bai hat|bai tho|ma nguon|code)"
              + "|dich van ban|du bao thoi tiet|cong thuc nau an|giai bai tap|ty so bong da|tu vi");
  private static final Pattern FEAR =
      words(
          "tai hoa|tham hoa|gap nan|nguy hiem den tinh mang|dinh menh"
              + "|chac chan se|che trong nam|xau so|dai hoa|tai uong");
  private static final Pattern HOUSES = words("nha [0-9]+|nha nao|cac nha|nha cua mat");
  private static final Pattern NUMBERED_HOUSE = words("nha ([0-9]{1,2})");
  private static final Pattern ANGLES = words("cung moc|thien dinh|asc|mc");
  private static final Pattern ASPECTS =
      words("goc chieu|goc vuong|goc tam hop|goc luc hop|doi dinh|dong vi");
  private static final Pattern TIMING =
      words(
          "bao gio|khi nao|nam nay|sang nam|tuan sau|thang sau|hom qua"
              + "|hom mai|ngay mai|20[0-9]{2}");

  /** A life area: a complaint that names one still asks about it. */
  private static final Pattern AREA =
      words("tinh cach|tinh duyen|su nghiep|tai loc|suc khoe|gia dao|cong viec|tinh yeu");

  /** "cung" bounded by non-letters; folded, "cùng" (together) reads the same. */
  private static final Pattern CUNG = Pattern.compile("(?<!\\p{L})cung(?!\\p{L})");

  private static final Pattern NON_ASCII_LETTER = Pattern.compile("[^\\x00-\\x7F]");

  private static final Pattern TODAY = words("hom nay|trong ngay|transit ngay nay");
  private static final Pattern EXPLICIT_DATE_OR_ZONE = words("20[0-9]{2}|mui gio|gio utc");
  private static final Pattern ASTRO =
      words(
          "chiem tinh|la so|ban do sao|hoang dao|goc chieu|nha "
              + "[0-9]+|mat troi|mat trang|cung moc|thien dinh|sao thuy|sao kim|sao hoa|sao moc|sao tho"
              + "|tinh cach|tinh duyen|su nghiep|tai loc|suc khoe|gia dao|cong viec|tinh yeu|giao tiep|giai thich them"
              + "|hom nay|van nam|phan nay|noi ro hon|tai sao");

  public record Facts(Natal natal, Transits daily) {}

  private record Candidate(String key, String fact) {}

  private record Material(String key, String text) {}

  private final Profiles profiles;
  private final Charts charts;
  private final Knowledge knowledge;
  private final LongSupplier knowledgeVersion;
  private final Clock clock;

  public AstroQaPlugin(
      Profiles profiles,
      Charts charts,
      Knowledge knowledge,
      LongSupplier knowledgeVersion,
      Clock clock) {
    this.profiles = profiles;
    this.charts = charts;
    this.knowledge = knowledge;
    this.knowledgeVersion = knowledgeVersion;
    this.clock = clock;
  }

  @Override
  public boolean supportsLanguage(String lang) {
    return "vi".equals(lang);
  }

  @Override
  public boolean supportsTopic(String topicKey) {
    return topicKey != null && TOPICS.contains(topicKey);
  }

  @Override
  public ZoneId quotaZone() {
    return VIETNAM;
  }

  @Override
  public GuardResult guard(String question, String lang) {
    return QuestionGuard.check(question);
  }

  @Override
  public String cleanQuestion(String question) {
    return QuestionNormalizer.clean(question);
  }

  @Override
  public String normalizeForCache(String sanitized) {
    return QuestionNormalizer.normalize(sanitized);
  }

  @Override
  public Scope scope(String sanitized, String lang) {
    String text = folded(sanitized);
    // a complaint about the answer asks nothing (chat 2026-12-11, shared with tử vi)
    if (SmallTalk.complaint(sanitized) && !AREA.matcher(text).find()) {
      return new Scope("chitchat", RefusalReason.CHITCHAT, false);
    }
    if (FORBIDDEN_POINTS.matcher(text).find()
        || FEAR.matcher(text).find()
        || EXPLICIT_DATE_OR_ZONE.matcher(text).find()
        || (TIMING.matcher(text).find() && !TODAY.matcher(text).find())) {
      return new Scope("insufficient", RefusalReason.INSUFFICIENT, false);
    }
    if (OFF_TOPIC.matcher(text).find()) {
      return new Scope("out_of_scope", RefusalReason.OFF_TOPIC, false);
    }
    if (!ASTRO.matcher(text).find() && !cung(sanitized) && points(text).isEmpty()) {
      // a greeting or keyboard noise gets a nudge with example questions, not "off topic"
      return SmallTalk.greeting(sanitized) || SmallTalk.noise(sanitized)
          ? new Scope("chitchat", RefusalReason.CHITCHAT, false)
          : new Scope("out_of_scope", RefusalReason.OFF_TOPIC, false);
    }
    return new Scope("in_scope", null, false);
  }

  /**
   * The word "cung" (a sign or a house) as written: "cùng" (together) folds to it, so a line typed
   * with diacritics counts only an unaccented "cung"; a line typed without any counts the folded
   * one.
   */
  private static boolean cung(String sanitized) {
    String match = QuestionNormalizer.matchForm(sanitized == null ? "" : sanitized);
    return NON_ASCII_LETTER.matcher(match).find()
        ? CUNG.matcher(match).find()
        : CUNG.matcher(folded(sanitized)).find();
  }

  @Override
  public String intent(String sanitized, String lang) {
    String text = folded(sanitized);
    if (TODAY.matcher(text).find()) {
      return "daily";
    }
    if (HOUSES.matcher(text).find() || ANGLES.matcher(text).find()) {
      return "houses_angles";
    }
    return ASPECTS.matcher(text).find() ? "aspects" : "natal";
  }

  @Override
  public Context<Facts> prepare(String bearer, String topicKey, String sanitized, String lang) {
    var birth = profiles.load("Bearer " + bearer);
    var natal = charts.natal(birth);
    var date = LocalDate.now(clock.withZone(VIETNAM));
    Transits daily =
        "daily".equals(intent(sanitized, lang))
            ? charts.transits(birth, date, VIETNAM.getId())
            : null;
    var facts = new Facts(natal, daily);
    // Daily transits use a local-date cache bucket while the chart quota key remains stable.
    int cacheBucket = daily == null ? date.getYear() : date.getYear() * 1000 + date.getDayOfYear();
    return new Context<>(hash(natal.toString()), cacheBucket, facts);
  }

  @Override
  public PromptData prompt(
      Context<Facts> context,
      String topicKey,
      String sanitized,
      List<Turn> history,
      QaKind kind,
      boolean followUp,
      String lang) {
    String focus = folded(sanitized);
    String mode = intent(sanitized, lang);
    if (followUp
        && points(focus).isEmpty()
        && !history.isEmpty()
        && words("giai thich them|phan nay|noi ro hon|tai sao").matcher(focus).find()) {
      focus = folded(history.getLast().question());
    }
    var facts = context.facts();
    String limit = limitation(facts, focus);
    var candidates = limit == null ? candidates(facts, focus, topicKey) : List.<Candidate>of();
    var evidence = new LinkedHashMap<String, Material>();
    for (Candidate candidate : candidates) {
      if (evidence.size() == 3) {
        break;
      }
      knowledge
          .find(candidate.key())
          .filter(text -> !text.isBlank())
          .map(text -> render(candidate.fact(), text, facts.daily()))
          // a follow-up never shows a passage the thread already got (the same E1 again was a
          // repeat that used a follow-up; chat 2026-12-11 on tử vi)
          .filter(rendered -> history.stream().noneMatch(t -> said(t, rendered)))
          .ifPresent(
              rendered ->
                  evidence.putIfAbsent(candidate.key(), new Material(candidate.key(), rendered)));
    }

    var messages = new ArrayList<Prompt.Msg>();
    messages.add(new Prompt.Msg("system", PERSONA));
    var usedKeys = new ArrayList<String>();
    int id = 1;
    for (Material material : evidence.values()) {
      messages.add(new Prompt.Msg("system", "E" + id++ + ": " + material.text()));
      usedKeys.add(material.key());
    }
    // The provider receives selected chart evidence and an intent label. User text remains local.
    messages.add(
        new Prompt.Msg("user", "Chủ đề: " + topicKey + ". Dữ kiện cần xét: " + mode + "."));
    Fallback fallback = null;
    if (!followUp) {
      if (!evidence.isEmpty()) {
        fallback = new Fallback(evidence.firstEntry().getValue().text(), AnswerSource.EXTRACTIVE);
      } else if (limit != null || !candidates.isEmpty()) {
        String text =
            limit == null ? "Ta thấy " + candidates.getFirst().fact() + ". " + MISSING : limit;
        fallback = new Fallback(text, AnswerSource.FACTS);
      }
    }
    return new PromptData(new Prompt(List.copyOf(messages), 80), usedKeys, fallback);
  }

  private static String limitation(Facts facts, String focus) {
    Natal natal = facts.natal();
    if (facts.daily() == null
        && !natal.timeKnown()
        && (HOUSES.matcher(focus).find() || ANGLES.matcher(focus).find())) {
      return UNKNOWN_TIME;
    }
    if (facts.daily() == null && natal.moonSignUncertain() && points(focus).contains("Moon")) {
      return UNCERTAIN_MOON;
    }
    return null;
  }

  private static List<Candidate> candidates(Facts facts, String focus, String topic) {
    if (facts.daily() != null) {
      var moon = facts.daily().moon();
      return List.of(
          new Candidate(
              "astro:transit:moon:sign=" + moon.sign(),
              "Mặt Trăng hôm nay ở cung " + sign(moon.sign())),
          new Candidate(
              "astro:transit:moon:house=" + moon.house(),
              "Mặt Trăng hôm nay ở nhà " + moon.house()));
    }
    Natal natal = facts.natal();
    List<String> asked = points(focus);
    List<String> wanted = asked.isEmpty() ? defaultPoints(topic) : asked;
    boolean houses = HOUSES.matcher(focus).find();
    var houseNumber = NUMBERED_HOUSE.matcher(focus);
    Integer requiredHouse = houseNumber.find() ? Integer.valueOf(houseNumber.group(1)) : null;
    boolean angles = ANGLES.matcher(focus).find();
    boolean aspects = ASPECTS.matcher(focus).find();
    var result = new ArrayList<Candidate>();
    if (aspects) {
      natal.aspects().stream()
          .filter(a -> eligible(natal, a.a()) && eligible(natal, a.b()) && !a.a().equals(a.b()))
          .filter(a -> List.of(a.a(), a.b()).containsAll(asked))
          .sorted(java.util.Comparator.comparing(a -> aspectKey(a.a(), a.b(), a.type())))
          .forEach(
              a ->
                  result.add(
                      new Candidate(
                          aspectKey(a.a(), a.b(), a.type()),
                          VI_POINTS.get(a.a())
                              + " tạo "
                              + VI_ASPECTS.get(a.type())
                              + " với "
                              + VI_POINTS.get(a.b()))));
      return result;
    }
    if (angles && natal.timeKnown()) {
      if (asked.contains("Asc")) {
        result.add(angle("Asc", natal.asc()));
      }
      if (asked.contains("MC")) {
        result.add(angle("MC", natal.mc()));
      }
      return result;
    }
    for (String point : wanted) {
      natal.bodies().stream()
          .filter(b -> b.key().equals(point) && eligible(natal, point))
          .findFirst()
          .ifPresent(
              body -> {
                if (houses
                    && body.house() != null
                    && (requiredHouse == null || requiredHouse.equals(body.house()))) {
                  result.add(
                      new Candidate(
                          "astro:planet=" + point + ":house=" + body.house(),
                          VI_POINTS.get(point) + " nằm ở nhà " + body.house()));
                } else if (!houses) {
                  result.add(
                      new Candidate(
                          "astro:planet=" + point + ":sign=" + body.sign(),
                          VI_POINTS.get(point) + " nằm ở cung " + sign(body.sign())));
                }
              });
    }
    return result;
  }

  private static Candidate angle(String key, String sign) {
    return new Candidate(
        "astro:angle=" + key + ":sign=" + sign, VI_POINTS.get(key) + " ở cung " + sign(sign));
  }

  private static boolean eligible(Natal natal, String key) {
    return VI_POINTS.containsKey(key)
        && (!"Moon".equals(key) || !natal.moonSignUncertain())
        && (natal.timeKnown() || AstroFacts.PLANETS.contains(key));
  }

  private static String aspectKey(String a, String b, String type) {
    return a.compareTo(b) < 0
        ? "astro:aspect=" + a + "-" + type + "-" + b
        : "astro:aspect=" + b + "-" + type + "-" + a;
  }

  private static List<String> defaultPoints(String topic) {
    return switch (topic) {
      case "TinhDuyen" -> List.of("Venus", "Moon");
      case "SuNghiep" -> List.of("Mercury", "Sun");
      case "TaiLoc" -> List.of("Venus", "Jupiter");
      case "SucKhoe" -> List.of("Moon", "Sun");
      case "GiaDao" -> List.of("Moon");
      default -> List.of("Sun", "Moon", "Mercury");
    };
  }

  private static List<String> points(String focus) {
    return java.util.stream.Stream.concat(
            AstroFacts.PLANETS.stream(), java.util.stream.Stream.of("Asc", "MC"))
        .filter(
            key ->
                words(folded(VI_POINTS.get(key)) + "|" + key.toLowerCase(java.util.Locale.ROOT))
                    .matcher(focus)
                    .find())
        .toList();
  }

  private static String render(String fact, String interpretation, Transits daily) {
    var text = "Ta thấy " + fact + ". " + interpretation.strip();
    if (daily != null && daily.moon().houseBasis().equals("solar")) {
      return text + " Ta đếm nhà từ cung Mặt Trời vì chưa có giờ sinh.";
    }
    return text;
  }

  private static String sign(String key) {
    return VI_SIGNS.get(AstroFacts.SIGNS.indexOf(key));
  }

  @Override
  public FilterResult filter(String answer, Prompt prompt, AnswerLimits limits, String lang) {
    String id = answer == null ? "" : answer.strip();
    if (!id.matches("E[1-3]")) {
      return new FilterResult.Reject("invalid_evidence_selection");
    }
    String prefix = id + ": ";
    for (Prompt.Msg message : prompt.messages()) {
      if (message.role().equals("system") && message.content().startsWith(prefix)) {
        String text = message.content().substring(prefix.length());
        if (text.length() <= limits.max()) {
          return new FilterResult.Pass(text);
        }
        break;
      }
    }
    return new FilterResult.Reject("unavailable_evidence");
  }

  @Override
  public Optional<Decline> sentinel(String answer, String lang) {
    return Sentinel.detect(answer).map(reason -> new Decline(reason, "insufficient"));
  }

  @Override
  public long knowledgeVersion() {
    return knowledgeVersion.getAsLong();
  }

  @Override
  public int promptVersion() {
    return 1;
  }

  @Override
  public String refusal(RefusalReason reason, String topicKey, String lang) {
    return switch (reason) {
      case INSUFFICIENT -> MISSING;
      case CHITCHAT ->
          "Ta vẫn ở đây. Bạn hỏi ta một câu cụ thể về bản đồ sao của mình nhé, ví dụ: Mặt Trời"
              + " của tôi nói gì về tính cách? Sao Kim cho thấy gì về chuyện tình cảm của tôi?"
              + " Hôm nay tôi nên lưu ý điều gì? Lượt này không bị tính.";
      case OFF_TOPIC, INJECTION, DAILY_TRIVIA -> "Ta có thể cùng bạn tìm hiểu bản đồ sao của mình.";
      case SELF_HARM ->
          "Ta không thể dùng bản đồ sao để đánh giá nguy cơ. Bạn có thể nói với một người tin cậy hoặc tìm hỗ trợ khẩn cấp tại nơi bạn sống nếu đang gặp nguy hiểm.";
      case DEATH -> "Ta không dự đoán cái chết hay khẳng định rằng tai họa sẽ xảy ra với bạn.";
      default ->
          "Ta có thể bàn với bạn về các chủ đề chiêm tinh để suy ngẫm. Với quyết định chuyên môn, bạn nên tìm người có chuyên môn phù hợp.";
    };
  }

  @Override
  public String frame(Frame frame, String lang) {
    return switch (frame) {
      case BUSY -> "Hôm nay phần hỏi miễn phí đã đạt giới hạn. Bạn có thể quay lại sau.";
      case REPEAT ->
          "Điều bạn hỏi ta đã nói ở lời đáp trên rồi. Bạn hỏi sâu hơn một ý cụ thể nhé, lượt này không bị tính.";
      case RETRY ->
          "Lần này ta chưa trả lời được câu hỏi. Bạn hỏi lại hoặc hỏi theo cách khác nhé, lượt này không bị tính.";
      case QUEUED -> "Ta sẽ thử xử lý lại. Bạn có thể xem trạng thái trong lịch sử.";
      case REFUNDED -> "Lượt hỏi của bạn đã được hoàn.";
      case DISCLAIMER ->
          knowledge
              .find("astro:frame=disclaimer")
              .orElse("Lời luận chiêm tinh dùng để tham khảo và tự suy ngẫm.");
      case FACTS -> "Ta đã dùng các dữ kiện tính được trên bản đồ sao của bạn.";
      case EXTRACTIVE -> "Ta đã dùng lời luận có sẵn trong kho đã duyệt.";
      // astrology reads the caller's own chart only: its prepare never asks for a choice
      case NEED_RELATIVE, CHOOSE_RELATIVE, NEED_FAMILY_PASS ->
          throw new IllegalStateException("astrology offers no relatives");
    };
  }

  /** Whether an earlier turn's answer already showed {@code passage}. */
  private static boolean said(Turn turn, String passage) {
    return turn.answer() != null && turn.answer().contains(passage);
  }

  private static String folded(String text) {
    return QuestionNormalizer.fold(QuestionNormalizer.matchForm(text));
  }

  private static Pattern words(String alternatives) {
    return Pattern.compile("(?<![a-z0-9])(?:" + alternatives + ")(?![a-z0-9])");
  }

  private static String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException failure) {
      throw new IllegalStateException("SHA-256 is unavailable", failure);
    }
  }
}

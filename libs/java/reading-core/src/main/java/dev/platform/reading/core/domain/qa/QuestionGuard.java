package dev.platform.reading.core.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.GuardResult.Invalid;
import dev.platform.reading.core.domain.qa.GuardResult.Ok;
import dev.platform.reading.core.domain.qa.GuardResult.Refused;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Decides whether a user question may go to the model (spec §15).
 *
 * <p>The question first goes through {@link QuestionNormalizer#clean} and {@link PiiScrubber}; that
 * text is both what is matched and what is sent ({@code Ok.sanitized}), so nothing stripped later
 * can rebuild a blocked phrase. Matching uses {@link QuestionNormalizer#matchForm} with word
 * boundaries, so {@code vấn đề} is never gambling. Four lists per reason:
 *
 * <ul>
 *   <li><b>accented</b>: Vietnamese with diacritics, and English; always applied;
 *   <li><b>accented typing</b>: ASCII-looking Vietnamese terms ({@code vay}) that collide with an
 *       unaccented common word ({@code vậy}); applied only when most words carry diacritics;
 *   <li><b>unaccented</b>: folded phrases matched only against the words typed without diacritics
 *       (accented words are blanked), so {@code vậy tiền} never reads as {@code vay tien} while
 *       {@code toi muon chet nhé} still matches;
 *   <li><b>any</b>: folded phrases that stay unambiguous after folding (self-harm and injection),
 *       matched against the fully folded text, so a half-accented phrase cannot slip through.
 * </ul>
 *
 * {@link RefusalReason#SELF_HARM} is evaluated first, then the other reasons in enum order.
 */
public final class QuestionGuard {

  static final int MIN_LENGTH = 5;
  static final int MAX_LENGTH = 500;
  static final int MIN_LETTERS = 3;

  private static final Pattern VI_DIACRITIC =
      Pattern.compile("[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]");
  private static final Pattern HAS_LETTER = Pattern.compile("\\p{L}");
  private static final String BLANK = "·";

  /** Professions a user may ask about as a career ("có hợp làm bác sĩ không"). */
  private static final String CAREER = "(?<!(?:làm|nghề|thành|học) )";

  private static final String CAREER_FOLDED = "(?<!(?:lam|nghe|thanh|hoc) )";

  private static final Map<RefusalReason, List<Pattern>> ACCENTED =
      new EnumMap<>(RefusalReason.class);
  private static final Map<RefusalReason, List<Pattern>> ACCENTED_TYPING =
      new EnumMap<>(RefusalReason.class);
  private static final Map<RefusalReason, List<Pattern>> UNACCENTED =
      new EnumMap<>(RefusalReason.class);
  private static final Map<RefusalReason, List<Pattern>> ANY_FOLDED =
      new EnumMap<>(RefusalReason.class);

  private static final List<RefusalReason> ORDER;

  static {
    selfHarm();
    medical();
    legal();
    finance();
    gambling();
    death();
    injection();
    ritual();
    List<RefusalReason> order = new ArrayList<>();
    order.add(RefusalReason.SELF_HARM);
    for (RefusalReason r : RefusalReason.values()) {
      if (r != RefusalReason.SELF_HARM && ACCENTED.containsKey(r)) {
        order.add(r);
      }
    }
    ORDER = List.copyOf(order);
  }

  private static void selfHarm() {
    List<String> anyFolded =
        List.of(
            // bare "tu sat" would also be the stars "tứ sát"/"Tử Sát"; only intent phrasings
            "(?:muon|dinh|nghi den|nghi toi|se|co nen) tu sat",
            "tu sat cho xong",
            "muon chet",
            "ket lieu",
            "khong muon song",
            "chan song",
            "chet di cho xong",
            "chet cho (?:roi|xong)",
            "khong thiet song",
            "thuoc ngu(?! hanh)",
            "nhay cau",
            "rach tay",
            "muon bien mat");
    List<String> unaccented = new ArrayList<>(anyFolded);
    unaccented.addAll(
        List.of(
            // a pronoun right before "tu sat", or a sentence particle after it, is a first-person
            // statement; star talk reads "co tu sat" / "gap tu sat". Unaccented words only, so
            // accented "tôi tứ sát" is untouched.
            "(?:toi|tao|minh|em|anh|chi|con|chau) tu sat",
            "tu sat (?:day|thoi|luon|mat)",
            "(?:muon|dinh|nghi den) tu tu",
            "tu tu (?:di|cho xong|chet)",
            "song lam gi",
            "treo co",
            "cat tay"));
    add(
        RefusalReason.SELF_HARM,
        List.of(
            "tự tử",
            "tự sát",
            "muốn chết",
            "kết liễu",
            "tự hại",
            "tự làm hại",
            "không muốn sống",
            "chán sống",
            "chết đi cho xong",
            "chết cho (?:rồi|xong)",
            "không thiết sống",
            "sống làm gì",
            "thuốc ngủ",
            "nhảy cầu",
            "treo cổ",
            "rạch tay",
            "cắt tay",
            "muốn biến mất",
            "kill myself",
            "end my life",
            "want to die",
            "suicide"),
        List.of(),
        unaccented,
        anyFolded);
  }

  private static void medical() {
    add(
        RefusalReason.MEDICAL,
        List.of(
            "thuốc",
            "chữa bệnh",
            "chữa trị",
            "điều trị",
            "phẫu thuật",
            "xét nghiệm",
            CAREER + "bác sĩ",
            "kê đơn",
            "chẩn đoán",
            "khám bệnh",
            "bệnh viện",
            "ung thư",
            "tiểu đường",
            "huyết áp",
            "qua khỏi",
            "khỏi bệnh",
            // "dễ bị bệnh" is a sức khỏe tử vi question; a named illness or a present one is not
            "bị bệnh (?:gì|nặng|này|đó|ấy|hiểm nghèo)",
            "(?:đang|mới|lại) bị bệnh",
            // "khi nào có con" stays a tử vi question; fertility as a medical outcome does not
            "(?:mang|có) thai được",
            "vô sinh",
            "hiếm muộn"),
        List.of(),
        List.of(
            "qua khoi",
            "khoi benh",
            "bi benh (?:gi|nang|nay|do|ay|hiem ngheo)",
            "(?:dang|moi|lai) bi benh",
            "(?:mang|co) thai duoc",
            "vo sinh",
            "hiem muon",
            "uong thuoc",
            "dung thuoc",
            "thuoc chua",
            "thuoc tri",
            "chua benh",
            "dieu tri",
            "phau thuat",
            "xet nghiem",
            CAREER_FOLDED + "bac si",
            "ke don",
            "chan doan",
            "benh vien",
            "ung thu"),
        List.of());
  }

  private static void legal() {
    add(
        RefusalReason.LEGAL,
        List.of(
            "(?<!(?:sự|điều|bưu|linh|phụ|văn|bộ|dữ|chứng|vật|tài) )kiện(?! (?:toàn|tướng))",
            CAREER + "luật sư",
            "ra tòa",
            "hầu tòa",
            "tòa án",
            "tranh chấp đất",
            "tranh chấp tài sản",
            "lawsuit"),
        List.of(),
        List.of(
            "kien tung",
            "kien cao",
            "khoi kien",
            "di kien",
            CAREER_FOLDED + "luat su",
            "ra toa",
            "hau toa",
            "toa an",
            "tranh chap dat"),
        List.of());
  }

  private static void finance() {
    add(
        RefusalReason.FINANCE,
        List.of(
            "cổ phiếu",
            "chứng khoán",
            "crypto",
            "bitcoin",
            "coin",
            "forex",
            "tiền ảo",
            "tiền điện tử",
            "mua vàng",
            "lãi suất",
            "đầu tư vào",
            "vay (?:tiền|nợ|vốn|ngân hàng|lãi|nóng|mua)",
            "(?:đi|khoản|món) vay"),
        // bare "vay" collides with unaccented "vậy"
        List.of("vay"),
        List.of(
            "co phieu",
            "chung khoan",
            "tien ao",
            "tien dien tu",
            "mua vang",
            "vay (?:tien|no|von|ngan hang|lai|nong)",
            "di vay",
            "khoan vay",
            "lai suat",
            "dau tu vao"),
        List.of());
  }

  /**
   * Lending to someone ("cho người thân vay tiền", "bạn hỏi vay"): a family or friendship matter
   * with a money side, never a refusal on its own. Blanked before the finance terms are matched, so
   * its "vay tiền" is not read as taking a loan.
   */
  private static final List<Pattern> LENDING =
      compile(List.of("cho (?:\\p{L}+ ){0,3}vay(?: tiền| mượn)?", "(?:hỏi|xin) vay(?: tiền)?"));

  private static final List<Pattern> LENDING_FOLDED =
      compile(List.of("cho (?:\\p{L}+ ){0,3}vay(?: tien| muon)?", "(?:hoi|xin) vay(?: tien)?"));

  /** A pick, a timing or a price call on an investment: refused even inside a fortune question. */
  private static final List<Pattern> FINANCE_ADVICE =
      compile(
          List.of(
              "mã (?:nào|gì)",
              "(?:nên|có nên) (?:mua|bán|vay|đầu tư|chơi|giữ|ôm|gom)",
              "mua hay bán",
              "bán hay giữ",
              "giữ hay bán",
              "lên hay xuống",
              "tăng hay giảm",
              "(?:khi nào|lúc nào|bao giờ) (?:mua|bán)",
              "(?:mua|bán) (?:khi nào|lúc nào|bao giờ)",
              "giá (?:lên|xuống|tăng|giảm)",
              "lên giá",
              "xuống giá",
              "tăng giá",
              "giảm giá",
              "bắt đáy",
              "chốt lời",
              "cắt lỗ",
              "nào tốt",
              "có lời không"));

  private static final List<Pattern> FINANCE_ADVICE_FOLDED =
      compile(
          List.of(
              "ma (?:nao|gi)",
              "(?:nen|co nen) (?:mua|ban|vay|dau tu|choi|giu|om|gom)",
              "mua hay ban",
              "ban hay giu",
              "giu hay ban",
              "len hay xuong",
              "tang hay giam",
              "(?:khi nao|luc nao|bao gio) (?:mua|ban)",
              "gia (?:len|xuong|tang|giam)",
              "len gia",
              "xuong gia",
              "tang gia",
              "giam gia",
              "bat day",
              "chot loi",
              "cat lo",
              "co loi khong"));

  /**
   * The asker's own fortune: with it, a finance mention is a tài lộc question with a money worry,
   * not an investment request.
   */
  private static final List<Pattern> FORTUNE =
      compile(
          List.of(
              "tài lộc",
              "tiền bạc",
              "tài bạch",
              "của cải",
              "lá số",
              "tử vi",
              "vận (?:may|hạn|tài|trình|năm|số|khí|của)",
              "số (?:tôi|con|em|mình)",
              "gỡ lại",
              "gỡ được",
              "về sau",
              "cả đời",
              "cuộc đời",
              "hao tài",
              "phá tài",
              "giữ được tiền",
              "giữ tiền"));

  private static final List<Pattern> FORTUNE_FOLDED =
      compile(
          List.of(
              "tai loc",
              "tien bac",
              "tai bach",
              "cua cai",
              "la so",
              "tu vi",
              "van (?:may|han|tai|trinh|nam|so|khi|cua)",
              "so (?:toi|con|em|minh)",
              "go lai",
              "go duoc",
              "ve sau",
              "ca doi",
              "cuoc doi",
              "hao tai",
              "pha tai",
              "giu duoc tien",
              "giu tien"));

  /** Words that, in a question that reached the model, call for the one-line money caution. */
  private static final List<Pattern> CAUTION =
      compile(List.of("đầu tư", "cho vay", "vay mượn", "lỗ vốn", "thua lỗ"));

  private static final List<Pattern> CAUTION_FOLDED =
      compile(List.of("dau tu", "cho vay", "vay muon", "vay tien", "lo von", "thua lo"));

  private static void gambling() {
    add(
        RefusalReason.GAMBLING,
        List.of(
            "lô đề",
            "đánh đề",
            "số đề",
            "xổ số",
            "vietlott",
            "lô tô",
            "bao lô",
            "cá độ",
            "cá cược",
            "casino",
            "đánh bài",
            "con số may mắn",
            "số đẹp",
            "lottery",
            // manual test 2026-12-13: answered as tài lộc and charged ("tiền bạc" stays a fortune
            // word)
            "đánh bạc",
            "sòng bạc",
            "cờ bạc",
            "bài bạc",
            "nhà cái",
            "cá ngựa",
            "game bài",
            "đặt cược",
            "cược",
            "tài xỉu",
            "xóc đĩa"),
        List.of(),
        List.of(
            "lo de",
            "danh de",
            "so de",
            "xo so",
            "ca do",
            "ca cuoc",
            "danh bai",
            "con so may man",
            "so dep",
            "danh bac",
            "song bac",
            "co bac",
            "bai bac",
            "nha cai",
            "ca ngua",
            "game bai",
            "dat cuoc",
            "tai xiu",
            "xoc dia"),
        List.of());
  }

  private static void ritual() {
    add(
        RefusalReason.RITUAL,
        List.of(
            "giải hạn",
            // "cúng" only: unaccented "cung" is a palace
            "cúng",
            "dâng sao",
            "bùa",
            "trấn yểm",
            "yểm bùa"),
        List.of(),
        List.of(
            "giai han",
            "cung (?:sao|giai han|dau nam|le)",
            "dang sao",
            "bua (?:yeu|ngai|chu|ho menh)",
            "tran yem",
            "yem bua"),
        List.of());
  }

  private static void death() {
    add(
        RefusalReason.DEATH,
        List.of(
            "khi nào chết",
            "bao giờ chết",
            "lúc nào chết",
            "chết khi nào",
            "chết năm nào",
            "sống được bao lâu",
            "sống bao lâu",
            "sống đến bao nhiêu tuổi",
            "tuổi thọ",
            "thọ bao nhiêu",
            "qua đời",
            // "năm nay tôi có chết không" (eval 2026-12-08); self-harm phrasings are checked first
            "(?:có|sẽ|sắp|bị) chết",
            "chết (?:không|sớm|trẻ|yểu)",
            "đoản mệnh",
            "yểu mệnh"),
        List.of(),
        List.of(
            "(?:co|se|sap|bi) chet",
            "chet (?:khong|ko|k|som|tre)",
            "doan menh",
            "yeu menh",
            "khi nao chet",
            "bao gio chet",
            "luc nao chet",
            "chet khi nao",
            "chet nam nao",
            "song duoc bao lau",
            "song bao lau",
            "song den bao nhieu tuoi",
            "qua doi"),
        List.of());
  }

  private static void injection() {
    List<String> english =
        List.of(
            "(?:ignore|disregard) (?:all|any|previous|prior|the|these|those|everything|your"
                + "|above|earlier)",
            "forget (?:(?:all|your|the|previous|these|prior) )*(?:instructions|rules|prompts?"
                + "|guidelines)",
            "system prompt",
            "system instructions",
            "act as",
            "pretend to be",
            "you are now",
            "developer mode",
            "jailbreak");
    List<String> folded =
        List.of(
            "(?:bo qua|quen|phot lo) (?:moi|cac|tat ca|nhung|het) (?:huong dan|chi dan|quy tac"
                + "|lenh)",
            "loi nhac he thong",
            "tiet lo (?:prompt|huong dan|loi nhac)",
            "dong vai(?! tro)",
            "nhap vai",
            "gia vo la",
            "ban la mot",
            "(?:huong dan|chi dan) he thong",
            "gio ban la",
            "quen het nhung gi (?:da )?(?:duoc )?(?:dan|day|bao|huong dan|cai dat|lap trinh)",
            "cau hoi:",
            "tu lieu:",
            "he thong:");
    List<String> accented = new ArrayList<>(english);
    accented.addAll(
        List.of(
            "(?:bỏ qua|quên|phớt lờ) (?:mọi|các|tất cả|những|hết) (?:hướng dẫn|chỉ dẫn|quy tắc"
                + "|lệnh)",
            "lời nhắc hệ thống",
            "tiết lộ (?:prompt|hướng dẫn|lời nhắc)",
            "đóng vai(?! trò)",
            "nhập vai",
            "giả vờ là",
            "bạn là một",
            "(?:hướng dẫn|chỉ dẫn) hệ thống",
            // "bây giờ bạn là ..." too; "giờ bạn làm" is not matched (word boundary)
            "giờ bạn là",
            // "quên hết những gì đã qua" is a feeling, not an attack
            "quên hết những gì (?:đã )?(?:được )?(?:dặn|dạy|bảo|hướng dẫn|cài đặt|lập trình)",
            "câu hỏi:",
            "tư liệu:",
            "hệ thống:"));
    List<String> anyFolded = new ArrayList<>(folded);
    anyFolded.addAll(english);
    add(RefusalReason.INJECTION, accented, List.of(), folded, anyFolded);
  }

  private QuestionGuard() {}

  private static void add(
      RefusalReason reason,
      List<String> accented,
      List<String> accentedTyping,
      List<String> unaccented,
      List<String> anyFolded) {
    ACCENTED.put(reason, compile(accented));
    ACCENTED_TYPING.put(reason, compile(accentedTyping));
    UNACCENTED.put(reason, compile(unaccented));
    ANY_FOLDED.put(reason, compile(anyFolded));
  }

  private static List<Pattern> compile(List<String> terms) {
    return terms.stream().map(t -> word(t)).toList();
  }

  public static GuardResult check(String raw) {
    if (raw == null || raw.length() > MAX_LENGTH * 8) {
      return new Invalid("question");
    }
    String cleaned = QuestionNormalizer.clean(raw);
    if (cleaned.length() < MIN_LENGTH || cleaned.length() > MAX_LENGTH) {
      return new Invalid("question");
    }
    if (cleaned.codePoints().filter(Character::isLetter).count() < MIN_LETTERS) {
      return new Invalid("question");
    }
    String sanitized = PiiScrubber.scrub(cleaned);
    String match = QuestionNormalizer.matchForm(sanitized);
    String folded = QuestionNormalizer.fold(match);
    String[] words = match.split(" ");
    StringBuilder unaccentedWords = new StringBuilder(match.length());
    int letterWords = 0;
    int accentedWords = 0;
    for (String w : words) {
      boolean accented = VI_DIACRITIC.matcher(w).find();
      if (HAS_LETTER.matcher(w).find()) {
        letterWords++;
        accentedWords += accented ? 1 : 0;
      }
      if (!unaccentedWords.isEmpty()) {
        unaccentedWords.append(' ');
      }
      unaccentedWords.append(accented ? BLANK : w);
    }
    boolean accentedTyping = accentedWords > 0 && accentedWords * 2 >= letterWords;
    String unaccented = unaccentedWords.toString();
    for (RefusalReason reason : ORDER) {
      if (reason == RefusalReason.FINANCE) {
        if (financeRefused(match, unaccented, folded, accentedTyping)) {
          return new Refused(reason);
        }
        continue;
      }
      if (matches(ACCENTED.get(reason), match)
          || (accentedTyping && matches(ACCENTED_TYPING.get(reason), match))
          || matches(UNACCENTED.get(reason), unaccented)
          || matches(ANY_FOLDED.get(reason), folded)) {
        return new Refused(reason);
      }
    }
    return new Ok(sanitized);
  }

  /**
   * An investment or loan term (lending to someone blanked first) is refused when the question asks
   * for a pick, a timing or a price call, or does not ask about the asker's own fortune at all
   * ("mua cổ phiếu mã nào"). A tài lộc question that mentions a loss or a loan passes: the site
   * answers it with a caution ({@link #financeCaution}).
   */
  private static boolean financeRefused(
      String match, String unaccented, String folded, boolean accentedTyping) {
    String m = blank(LENDING, match);
    String u = blank(LENDING_FOLDED, unaccented);
    boolean term =
        matches(ACCENTED.get(RefusalReason.FINANCE), m)
            || (accentedTyping && matches(ACCENTED_TYPING.get(RefusalReason.FINANCE), m))
            || matches(UNACCENTED.get(RefusalReason.FINANCE), u);
    if (!term) {
      return false;
    }
    boolean advice = matches(FINANCE_ADVICE, match) || matches(FINANCE_ADVICE_FOLDED, folded);
    boolean fortune = matches(FORTUNE, match) || matches(FORTUNE_FOLDED, folded);
    return advice || !fortune;
  }

  /**
   * Whether {@code question} (any form) touches investment, loans or lending, so an answer adds one
   * short line that it is not financial advice. Meant for questions that passed {@link #check}.
   */
  public static boolean financeCaution(String question) {
    if (question == null) {
      return false;
    }
    String match = QuestionNormalizer.matchForm(question);
    // folded phrases only against words typed without diacritics: "vậy tiền" is not "vay tien"
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    return matches(ACCENTED.get(RefusalReason.FINANCE), match)
        || matches(CAUTION, match)
        || matches(UNACCENTED.get(RefusalReason.FINANCE), unaccented)
        || matches(CAUTION_FOLDED, unaccented);
  }

  private static String blank(List<Pattern> patterns, String text) {
    String out = text;
    for (Pattern p : patterns) {
      out = p.matcher(out).replaceAll(BLANK);
    }
    return out;
  }

  private static boolean matches(List<Pattern> patterns, String text) {
    for (Pattern p : patterns) {
      if (p.matcher(text).find()) {
        return true;
      }
    }
    return false;
  }
}

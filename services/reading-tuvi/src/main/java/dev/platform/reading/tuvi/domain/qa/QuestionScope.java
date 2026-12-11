package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import dev.platform.reading.core.domain.qa.SmallTalk;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a question (that passed {@link QuestionGuard}) is something a tử vi chart answers,
 * decided before any model call. In order (a false refusal is worse than a wasted model call):
 *
 * <ol>
 *   <li>a tử vi term (lá số, mệnh, cung X, vận hạn, số tôi, tuổi, hợp tuổi, xem ngày...) is {@link
 *       Scope#IN_SCOPE};
 *   <li>an out-of-scope task (write code, a letter or an essay, translate, homework, cooking, food)
 *       is {@link Scope#OUT_OF_SCOPE}, even next to a bare intent word ("sắp phỏng vấn");
 *   <li>a time or life-area word (năm nay, bao giờ, sự nghiệp, sức khỏe...) or any intent is {@link
 *       Scope#IN_SCOPE};
 *   <li>another non-tử vi domain (weather, news, prices, sports) is {@link Scope#OUT_OF_SCOPE};
 *   <li>an everyday micro-choice (what to eat, wear, which road...) is {@link Scope#DAILY_TRIVIA};
 *   <li>a greeting, small talk or a complaint with no question in it ("lô, đang làm gì đấy", "tào
 *       lao") is {@link Scope#CHITCHAT}; a complaint wins even over a tử vi term ("tử vi gì mà tào
 *       lao"), unless an intent or a time/area word makes it a question;
 *   <li>anything else is {@link Scope#AMBIGUOUS}: the model decides when one is available.
 * </ol>
 *
 * Matched like {@link QuestionIntent}: accented phrases on {@link QuestionNormalizer#intentForm},
 * folded phrases on the words typed without diacritics, both with word boundaries. Bare words that
 * are also common Vietnamese ({@code sao} "why", {@code cung} in {@code cung cấp}, {@code vận} in
 * {@code vận chuyển}, {@code hợp} in {@code hợp đồng}) are only anchors inside longer phrases.
 */
public final class QuestionScope {

  /** Where a question stands; {@link #wire} is the metric label. */
  public enum Scope {
    IN_SCOPE,
    DAILY_TRIVIA,
    OUT_OF_SCOPE,
    /** Greeting, small talk or complaint: answered with a canned nudge, no model, no charge. */
    CHITCHAT,
    AMBIGUOUS;

    public String wire() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  /**
   * The scope and whether a tử vi term or a time/area word was present ({@code anchored}). An
   * in-scope question that matched only an intent word may still be ruled out by the model.
   */
  public record Decision(Scope scope, boolean anchored) {}

  private record Lexicon(List<Pattern> accented, List<Pattern> folded) {

    boolean matches(String match, String unaccented) {
      return any(accented, match) || any(folded, unaccented);
    }
  }

  /**
   * A task or domain the chart never answers: writing code, letters or essays, translation,
   * homework, cooking and food. Beats a bare intent word unless a tử vi term is present.
   */
  private static final Lexicon TASK =
      lexicon(
          "viết code|sửa code|lỗi code|code giúp|viết chương trình|code python|code java|python"
              + "|javascript|viết email|viết thư|viết bài|viết bài văn|viết đoạn văn|dịch sang"
              + " tiếng|dịch giúp|dịch câu|dịch thư|giải toán|giải bài tập|giải phương trình"
              + "|bài tập về nhà|làm bài tập|đạo hàm|tích phân|tóm tắt|công thức nấu|cách nấu"
              + "|đậu phụ|rán|chiên|món ăn|ngon không|write code|translate|recipe|homework"
              // writing for the asker (prod test 2026-12-11: "viết giúp tôi cái CV xin việc" was
              // read)
              + "|viết cv|làm cv|soạn cv|viết hộ|viết giúp|soạn giúp|sửa cv",
          "viet code|sua code|loi code|code giup|viet chuong trinh|code python|code java|python"
              + "|javascript|viet email|viet thu|viet bai|viet bai van|viet doan van|dich sang"
              + " tieng|dich giup|dich cau|dich thu|giai toan|giai bai tap|giai phuong trinh"
              + "|bai tap ve nha|lam bai tap|dao ham|tich phan|tom tat|cong thuc nau|cach nau"
              + "|dau phu|mon an|ngon khong|viet cv|lam cv|soan cv|viet ho|viet giup|soan giup"
              + "|sua cv");

  /** Other non-tử vi domains (weather, news, prices, sports, world facts): beaten by any intent. */
  private static final Lexicon DOMAIN =
      lexicon(
          "thời tiết|dự báo thời tiết|nhiệt độ|trời có mưa|trời mưa|tin tức|thời sự|giá vàng"
              + "|giá xăng|giá đô|bitcoin|coin|crypto|kết quả bóng đá|lịch thi đấu|tỷ số|thủ đô"
              + "|tổng thống|chatgpt|bạn là ai|bạn là gì|weather|news",
          "thoi tiet|du bao thoi tiet|nhiet do|troi co mua|troi mua|tin tuc|thoi su|gia vang"
              + "|gia xang|gia do|bitcoin|coin|crypto|ket qua bong da|lich thi dau|ty so|thu do"
              + "|tong thong|chatgpt|ban la ai");

  /**
   * Everyday micro-choices. A folded {@code an} + meal word never follows {@code binh}: "binh an ca
   * nam" is "bình an cả năm" and "binh an sang nam" is "bình an sang năm", not a meal.
   */
  private static final Lexicon DAILY_TRIVIA =
      lexicon(
          "ăn gì|ăn cá|ăn thịt|ăn rau|ăn trứng|ăn bún|ăn phở|ăn cơm|ăn sáng|ăn trưa|ăn tối"
              + "|ăn vặt|bữa sáng|bữa trưa|bữa tối|món gì|uống gì|uống cà phê|uống trà"
              + "|uống nước|uống bia|uống sữa|mặc gì|mặc áo|màu áo|mặc màu|áo màu|đi giày"
              + "|đi đường nào|đường nào|lối nào|đi chợ|đi siêu thị|mua áo|mua quần|mua giày"
              + "|mua điện thoại|mua son|mua túi|mua đồng hồ|mua quà|cắt tóc|nhuộm tóc"
              + "|gội đầu|ngủ trưa|mấy giờ ngủ|mấy giờ dậy|xem phim|chơi game|nghe nhạc"
              + "|đi cà phê|trà sữa|ra đường hôm nay"
              // what to carry or wear against the weather (prod test 2026-12-11: answered as a
              // reading)
              + "|mang ô|mang dù|cầm ô|đem ô|đem dù|mang áo mưa|mang áo khoác|mặc áo khoác|mặc ấm",
          "an gi|an thit|an rau|an trung|an bun|an pho|an vat|bua sang|bua trua|bua toi|mon gi"
              + "|(?<!binh )an ca|(?<!binh )an sang|(?<!binh )an trua|(?<!binh )an toi"
              + "|(?<!binh )an com"
              + "|uong gi|uong ca phe|uong tra|uong nuoc|uong bia|uong sua|mac gi|mac ao|mau ao"
              + "|mac mau|ao mau|di giay|di duong nao|duong nao|loi nao|di cho|di sieu thi"
              + "|mua ao|mua quan|mua giay|mua dien thoai|mua son|mua tui|mua dong ho|mua qua"
              + "|cat toc|nhuom toc|goi dau|ngu trua|may gio ngu|may gio day|xem phim|choi game"
              + "|nghe nhac|di ca phe|tra sua|ra duong hom nay"
              + "|mang o|mang du|cam o|dem o|dem du|mang ao mua|mang ao khoac|mac ao khoac|mac am");

  /** Tử vi terms: they win over every lexicon, tasks included. */
  private static final Lexicon STRONG_ANCHOR =
      lexicon(
          "tử vi|lá số|mệnh|bản mệnh|cung mệnh|cung thân|cung phu thê|cung quan lộc"
              + "|cung tài bạch|cung điền trạch|cung tử tức|cung huynh đệ|cung nô bộc"
              + "|cung thiên di|cung tật ách|cung phúc đức|cung phụ mẫu|chính tinh|sao chiếu"
              + "|sao hạn|sao tốt|sao xấu|vận hạn|vận may|vận số|vận mệnh|vận năm|vận trình"
              + "|vận khí|đại vận|tiểu vận|vận đỏ|vận đen|vận hôm nay|vận tháng|số tôi|số con"
              + "|số mình|số phận|số khổ|số sướng|tuổi|có hợp|hợp với|hợp tuổi|hợp mệnh"
              + "|hợp nhau|không hợp|xung|tương khắc|khắc tuổi|khắc mệnh|may mắn|ngày tốt"
              + "|giờ tốt|ngày đẹp|xem ngày|chọn ngày|khai trương",
          "tu vi|la so|ban menh|cung menh|cung than|cung phu the|cung quan loc|cung tai bach"
              + "|cung dien trach|cung tu tuc|cung huynh de|cung no boc|cung thien di"
              + "|cung tat ach|cung phuc duc|cung phu mau|chinh tinh|sao chieu|sao han|van han"
              + "|van may|van so|van menh|van nam|van trinh|van khi|dai van|tieu van|van do"
              + "|van den|van hom nay|so toi|so con|so minh|so phan|so kho|so suong|tuoi"
              + "|co hop|hop voi|hop tuoi|hop menh|hop nhau|khong hop|tuong khac|khac tuoi"
              + "|may man|ngay tot|gio tot|ngay dep|xem ngay|chon ngay|khai truong");

  /** Time and life-area words: they win over the domain and trivia lexicons, not over tasks. */
  private static final Lexicon WEAK_ANCHOR =
      lexicon(
          "năm nay|năm sau|năm tới|sang năm|tháng này|tháng sau|tháng tới|đầu năm|cuối năm"
              + "|tương lai|cuộc đời|tình duyên|công việc|sự nghiệp|tiền bạc|tài lộc|sức khỏe"
              + "|gia đạo|gia đình|hôn nhân|bao giờ|khi nào|năm nào|bình an"
              // the asker's nature and in-laws (eval 2026-12-08: ruled out by the model)
              + "|có số|tính cách|tính tình|tính nết|khó tính|điểm mạnh|điểm yếu|bản thân"
              + "|mẹ chồng|bố chồng|nhà chồng|mẹ vợ|bố vợ|nhà vợ",
          "nam nay|nam sau|nam toi|sang nam|thang nay|thang sau|thang toi|dau nam|cuoi nam"
              + "|tuong lai|cuoc doi|tinh duyen|cong viec|su nghiep|tien bac|tai loc|suc khoe"
              + "|gia dao|gia dinh|hon nhan|bao gio|khi nao|nam nao|binh an"
              + "|tinh cach|tinh tinh|tinh net|kho tinh|diem manh|diem yeu|ban than"
              + "|me chong|bo chong|nha chong|me vo|bo vo|nha vo");

  /** A calendar year: a tử vi question about a given year (a weak anchor). */
  private static final Pattern YEAR = Pattern.compile("(?<!\\d)(?:19|20)\\d{2}(?!\\d)");

  private QuestionScope() {}

  private static Lexicon lexicon(String accented, String folded) {
    return new Lexicon(compile(accented), compile(folded));
  }

  private static List<Pattern> compile(String alternatives) {
    return List.of(alternatives.split("\\|")).stream().map(p -> word(p)).toList();
  }

  private static boolean any(List<Pattern> patterns, String text) {
    return patterns.stream().anyMatch(p -> p.matcher(text).find());
  }

  /** The scope of {@code question} (in any form; sanitized, as sent to the model). */
  public static Scope decide(String question) {
    return decision(question).scope();
  }

  /** The scope, with whether an anchor was present (see the class order). */
  public static Decision decision(String question) {
    String q = question == null ? "" : question;
    String match = QuestionNormalizer.intentForm(q);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    boolean weak = WEAK_ANCHOR.matches(match, unaccented) || YEAR.matcher(match).find();
    boolean intent = !QuestionIntent.detect(q).intents().isEmpty();
    if (!weak && !intent && SmallTalk.complaint(q)) {
      return new Decision(Scope.CHITCHAT, false);
    }
    if (STRONG_ANCHOR.matches(match, unaccented)) {
      return new Decision(Scope.IN_SCOPE, true);
    }
    if (TASK.matches(match, unaccented)) {
      return new Decision(Scope.OUT_OF_SCOPE, false);
    }
    if (weak) {
      return new Decision(Scope.IN_SCOPE, true);
    }
    if (intent) {
      return new Decision(Scope.IN_SCOPE, false);
    }
    if (DOMAIN.matches(match, unaccented)) {
      return new Decision(Scope.OUT_OF_SCOPE, false);
    }
    if (DAILY_TRIVIA.matches(match, unaccented)) {
      return new Decision(Scope.DAILY_TRIVIA, false);
    }
    if (SmallTalk.greeting(q)) {
      return new Decision(Scope.CHITCHAT, false);
    }
    if (SmallTalk.noise(q)) {
      return new Decision(Scope.CHITCHAT, false);
    }
    return new Decision(Scope.AMBIGUOUS, false);
  }
}

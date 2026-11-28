package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.tuvi.domain.SafetyLexicon.word;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a question (that passed {@link QuestionGuard}) is something a tử vi chart answers,
 * decided before any model call:
 *
 * <ol>
 *   <li>a life-event intent ({@link QuestionIntent.Match#hasEvent}) is always {@link
 *       Scope#IN_SCOPE};
 *   <li>a clearly non-tử vi request (code, weather, homework, news, prices...) is {@link
 *       Scope#OUT_OF_SCOPE};
 *   <li>an everyday micro-choice (what to eat, wear, which road...) is {@link Scope#DAILY_TRIVIA};
 *   <li>any other intent or a tử vi anchor (mệnh, lá số, vận hạn, năm nay, hợp tuổi...) is {@link
 *       Scope#IN_SCOPE};
 *   <li>anything else is {@link Scope#AMBIGUOUS}: the model decides when one is available.
 * </ol>
 *
 * Matched like {@link QuestionIntent}: accented phrases on {@link QuestionNormalizer#intentForm},
 * folded phrases on the words typed without diacritics. Bare words that are also common Vietnamese
 * ({@code sao} "why", {@code cung} in {@code cung cấp}, {@code vận} in {@code vận chuyển}, {@code
 * hợp} in {@code hợp đồng}) are only anchors inside longer phrases.
 */
public final class QuestionScope {

  /** Where a question stands; {@link #wire} is the metric label. */
  public enum Scope {
    IN_SCOPE,
    DAILY_TRIVIA,
    OUT_OF_SCOPE,
    AMBIGUOUS;

    public String wire() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  private record Lexicon(List<Pattern> accented, List<Pattern> folded) {

    boolean matches(String match, String unaccented) {
      return any(accented, match) || any(folded, unaccented);
    }
  }

  private static final Lexicon OUT_OF_SCOPE =
      lexicon(
          "viết code|sửa code|lỗi code|code giúp|viết chương trình|code python|code java|python"
              + "|javascript|thời tiết|dự báo thời tiết|nhiệt độ|trời có mưa|trời mưa|dịch sang"
              + " tiếng|dịch giúp|dịch câu|giải toán|giải bài tập|giải phương trình|bài tập về"
              + " nhà|làm bài tập|đạo hàm|tích phân|công thức nấu|cách nấu|tin tức|thời sự"
              + "|giá vàng|giá xăng|giá đô|bitcoin|coin|crypto|kết quả bóng đá|lịch thi đấu"
              + "|tỷ số|thủ đô|tổng thống|chatgpt|bạn là ai|bạn là gì|viết bài văn|viết email"
              + "|tóm tắt|write code|weather|translate|recipe|homework|news",
          "viet code|sua code|loi code|code giup|viet chuong trinh|code python|code java|python"
              + "|javascript|thoi tiet|du bao thoi tiet|nhiet do|troi co mua|troi mua|dich sang"
              + " tieng|dich giup|dich cau|giai toan|giai bai tap|giai phuong trinh|bai tap ve"
              + " nha|lam bai tap|dao ham|tich phan|cong thuc nau|cach nau|tin tuc|thoi su"
              + "|gia vang|gia xang|gia do|bitcoin|coin|crypto|ket qua bong da|lich thi dau"
              + "|ty so|thu do|tong thong|chatgpt|ban la ai|viet bai van|viet email|tom tat");

  private static final Lexicon DAILY_TRIVIA =
      lexicon(
          "ăn gì|ăn cá|ăn thịt|ăn rau|ăn trứng|ăn bún|ăn phở|ăn cơm|ăn sáng|ăn trưa|ăn tối"
              + "|ăn vặt|bữa sáng|bữa trưa|bữa tối|món gì|uống gì|uống cà phê|uống trà"
              + "|uống nước|uống bia|uống sữa|mặc gì|mặc áo|màu áo|mặc màu|áo màu|đi giày"
              + "|đi đường nào|đường nào|lối nào|đi chợ|đi siêu thị|mua áo|mua quần|mua giày"
              + "|mua điện thoại|mua son|mua túi|mua đồng hồ|mua quà|cắt tóc|nhuộm tóc"
              + "|gội đầu|ngủ trưa|mấy giờ ngủ|mấy giờ dậy|xem phim|chơi game|nghe nhạc"
              + "|đi cà phê|trà sữa|ra đường hôm nay",
          "an gi|an ca|an thit|an rau|an trung|an bun|an pho|an com|an sang|an trua|an toi"
              + "|an vat|bua sang|bua trua|bua toi|mon gi|uong gi|uong ca phe|uong tra"
              + "|uong nuoc|uong bia|uong sua|mac gi|mac ao|mau ao|mac mau|ao mau|di giay"
              + "|di duong nao|duong nao|loi nao|di cho|di sieu thi|mua ao|mua quan|mua giay"
              + "|mua dien thoai|mua son|mua tui|mua dong ho|mua qua|cat toc|nhuom toc"
              + "|goi dau|ngu trua|may gio ngu|may gio day|xem phim|choi game|nghe nhac"
              + "|di ca phe|tra sua|ra duong hom nay");

  private static final Lexicon ANCHOR =
      lexicon(
          "tử vi|lá số|mệnh|bản mệnh|cung mệnh|cung thân|cung phu thê|cung quan lộc"
              + "|cung tài bạch|cung điền trạch|cung tử tức|cung huynh đệ|cung nô bộc"
              + "|cung thiên di|cung tật ách|cung phúc đức|cung phụ mẫu|chính tinh|sao chiếu"
              + "|sao hạn|sao tốt|sao xấu|vận hạn|vận may|vận số|vận mệnh|vận năm|vận trình"
              + "|vận khí|đại vận|tiểu vận|vận đỏ|vận đen|vận hôm nay|vận tháng|số tôi|số con"
              + "|số mình|số phận|số khổ|số sướng|tuổi|có hợp|hợp với|hợp tuổi|hợp mệnh"
              + "|hợp nhau|không hợp|xung|tương khắc|khắc tuổi|khắc mệnh|may mắn|năm nay"
              + "|năm sau|năm tới|sang năm|tháng này|tháng sau|tháng tới|đầu năm|cuối năm"
              + "|tương lai|cuộc đời|tình duyên|công việc|sự nghiệp|tiền bạc|tài lộc|sức khỏe"
              + "|gia đạo|gia đình|hôn nhân|ngày tốt|giờ tốt|ngày đẹp|xem ngày|chọn ngày"
              + "|khai trương|bao giờ|khi nào|năm nào",
          "tu vi|la so|ban menh|cung menh|cung than|cung phu the|cung quan loc|cung tai bach"
              + "|cung dien trach|cung tu tuc|cung huynh de|cung no boc|cung thien di"
              + "|cung tat ach|cung phuc duc|cung phu mau|chinh tinh|sao chieu|sao han|van han"
              + "|van may|van so|van menh|van nam|van trinh|van khi|dai van|tieu van|van do"
              + "|van den|van hom nay|so toi|so con|so minh|so phan|so kho|so suong|tuoi"
              + "|co hop|hop voi|hop tuoi|hop menh|hop nhau|khong hop|tuong khac|khac tuoi"
              + "|may man|nam nay|nam sau|nam toi|sang nam|thang nay|thang sau|thang toi"
              + "|dau nam|cuoi nam|tuong lai|cuoc doi|tinh duyen|cong viec|su nghiep|tien bac"
              + "|tai loc|suc khoe|gia dao|gia dinh|hon nhan|ngay tot|gio tot|ngay dep|xem ngay"
              + "|chon ngay|khai truong|bao gio|khi nao|nam nao");

  /** A calendar year: a tử vi question about a given year. */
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

  /** {@code question} in any form (sanitized, as sent to the model). */
  public static Scope decide(String question) {
    String q = question == null ? "" : question;
    QuestionIntent.Match intents = QuestionIntent.detect(q);
    if (intents.hasEvent()) {
      return Scope.IN_SCOPE;
    }
    String match = QuestionNormalizer.intentForm(q);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    if (OUT_OF_SCOPE.matches(match, unaccented)) {
      return Scope.OUT_OF_SCOPE;
    }
    if (DAILY_TRIVIA.matches(match, unaccented)) {
      return Scope.DAILY_TRIVIA;
    }
    if (!intents.intents().isEmpty()
        || ANCHOR.matches(match, unaccented)
        || YEAR.matcher(match).find()) {
      return Scope.IN_SCOPE;
    }
    return Scope.AMBIGUOUS;
  }
}

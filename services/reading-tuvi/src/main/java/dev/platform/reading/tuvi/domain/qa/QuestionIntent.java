package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a question is about, beyond its topic chip: a synonym table from wordings to sub-intents,
 * each with the palaces that ground it and whether it is a "when" question by nature ({@code cưới}
 * asks when). Matched on {@link QuestionNormalizer#intentForm} (teen-code expanded): accented
 * phrases against the whole text, folded phrases only against the words typed without diacritics
 * (as {@link TimingIntent}), so {@code vô duyên} never reads as {@code vợ}. Folded phrases are
 * multi-word where folding is ambiguous ({@code cuoi} alone is also {@code cuối}).
 */
public final class QuestionIntent {

  /** Id when nothing matched (logs and metrics). */
  public static final String NONE = "none";

  /** One sub-intent; {@code palaces} are chart-svc palace keys. */
  public record Intent(String id, List<String> palaces, boolean timing) {}

  /** The matched intents, earliest in the question first; {@code primary} is the first one. */
  public record Match(List<Intent> intents) {

    public static final Match EMPTY = new Match(List.of());

    public String primary() {
      return intents.isEmpty() ? NONE : intents.getFirst().id();
    }

    public boolean timing() {
      return intents.stream().anyMatch(Intent::timing);
    }

    /** Palaces of every matched intent, in match order, distinct. */
    public List<String> palaces() {
      Set<String> out = new LinkedHashSet<>();
      intents.forEach(i -> out.addAll(i.palaces()));
      return List.copyOf(out);
    }
  }

  private record Entry(Intent intent, List<Pattern> accented, List<Pattern> folded) {}

  private static final List<Entry> TABLE = new ArrayList<>();

  /** Relations and areas of life (tier 1); every other intent with palaces is an event (tier 0). */
  private static final Set<String> BROAD =
      Set.of("love", "spouse", "parents", "siblings", "colleagues", "money", "health", "career");

  private static int tier(Intent i) {
    if (i.palaces().isEmpty()) {
      return 2;
    }
    return BROAD.contains(i.id()) ? 1 : 0;
  }

  static {
    add(
        "marriage",
        List.of("PhuThe"),
        true,
        "cưới|kết hôn|lấy chồng|lấy vợ|thành hôn|lập gia đình|thành gia|về chung một nhà"
            + "|lấy được chồng|lấy được vợ"
            + "|xuất giá|rước dâu",
        "ket hon|lay chong|lay vo|dam cuoi|cuoi hoi|lap gia dinh|thanh hon|cuoi vo|cuoi chong"
            + "|lay duoc chong|lay duoc vo"
            + "|cuoi duoc|duoc cuoi|bao gio cuoi|khi nao cuoi|nam nao cuoi|cuoi som|cuoi muon"
            + "|thanh gia");
    add(
        "breakup",
        List.of("PhuThe"),
        false,
        "chia tay|ly hôn|li hôn|ly dị|li dị|ly thân|đổ vỡ|ngoại tình|tái hợp|quay lại với"
            + "|người cũ|người yêu cũ|phản bội|cắm sừng|người thứ ba|tiểu tam",
        "chia tay|ly hon|li hon|ly di|li di|ly than|do vo|ngoai tinh|tai hop|quay lai voi"
            + "|nguoi cu|nguoi yeu cu|phan boi|cam sung|nguoi thu ba|tieu tam");
    add(
        "love",
        List.of("PhuThe"),
        false,
        "người yêu|tình yêu|yêu đương|hẹn hò|crush|thả thính|có bồ|bạn trai|bạn gái|người ấy"
            + "|duyên phận|tình duyên|nửa kia|ế|độc thân|thoát ế|chính duyên|đào hoa|tỏ tình"
            + "|tán tỉnh|yêu ai|yêu được|mối tình|tình cảm|người thương|gặp được ai",
        "nguoi yeu|tinh yeu|yeu duong|hen ho|crush|tha thinh|co bo|ban trai|ban gai|nguoi ay"
            + "|duyen phan|tinh duyen|nua kia|doc than|thoat e|chinh duyen|dao hoa|to tinh"
            + "|tan tinh|moi tinh|tinh cam|nguoi thuong");
    add(
        "spouse",
        List.of("PhuThe"),
        false,
        "vợ|chồng|vợ chồng|ông xã|bà xã|hôn nhân|gia đình nhỏ|phu thê",
        "vo chong|ong xa|ba xa|hon nhan|phu the|chong toi|vo toi|chong em|vo em|chong con"
            + "|vo con|chong minh|vo minh");
    add(
        "children",
        List.of("TuTuc"),
        false,
        "con cái|sinh con|có con|có bầu|mang thai|có thai|con trai|con gái|đứa con|sinh nở"
            + "|hiếm muộn|em bé|đẻ|con đầu lòng|con thứ|sinh đôi|nuôi con|con của tôi|tử tức"
            + "|con tôi|con mình",
        "con cai|sinh con|co con|co bau|mang thai|co thai|con trai|con gai|dua con|sinh no"
            + "|hiem muon|em be|sinh em be|con dau long|nuoi con|tu tuc");
    add(
        "job_change",
        List.of("QuanLoc", "ThienDi"),
        false,
        "chuyển việc|nhảy việc|đổi nghề|đổi việc|nghỉ việc|bỏ việc|chuyển nghề|chuyển công ty"
            + "|chuyển công việc|đổi công việc"
            + "|chuyển ngành|việc mới|công việc mới|nghỉ làm|sang công ty|công ty mới|trái ngành"
            + "|rẽ hướng",
        "chuyen viec|nhay viec|doi nghe|doi viec|nghi viec|bo viec|chuyen nghe|chuyen cong ty"
            + "|chuyen cong viec|doi cong viec"
            + "|chuyen nganh|viec moi|cong viec moi|nghi lam|sang cong ty|cong ty moi|trai nganh");
    add(
        "job_search",
        List.of("QuanLoc"),
        false,
        "tìm việc|xin việc|thất nghiệp|phỏng vấn|được nhận|kiếm việc|có việc|việc làm"
            + "|tìm được việc|xin được việc|kiếm được việc",
        "tim viec|xin viec|that nghiep|phong van|duoc nhan|kiem viec|co viec|viec lam"
            + "|tim duoc viec|xin duoc viec|kiem duoc viec");
    add(
        "promotion",
        List.of("QuanLoc"),
        false,
        "thăng chức|thăng tiến|lên chức|tăng lương|lên lương|đề bạt|sếp|cấp trên|chức vụ"
            + "|quan lộc|danh tiếng|công danh|địa vị|quản lý",
        "thang chuc|thang tien|len chuc|tang luong|len luong|de bat|cap tren|chuc vu"
            + "|quan loc|danh tieng|cong danh|dia vi");
    add(
        "business",
        List.of("QuanLoc", "TaiBach"),
        false,
        "kinh doanh|buôn bán|làm ăn|mở công ty|khởi nghiệp|mở quán|mở shop|mở cửa hàng"
            + "|bán hàng|bán online|làm chủ|hợp tác|góp vốn|làm riêng|tự kinh doanh",
        "kinh doanh|buon ban|lam an|mo cong ty|khoi nghiep|mo quan|mo shop|mo cua hang"
            + "|ban hang|ban online|lam chu|hop tac|gop von|lam rieng");
    add(
        "colleagues",
        List.of("NoBoc"),
        false,
        "đồng nghiệp|bạn bè|cấp dưới|nhân viên|bạn thân|tiểu nhân|quý nhân|đối tác|giao tiếp"
            + "|quan hệ xã hội|người giúp đỡ|nô bộc",
        "dong nghiep|ban be|cap duoi|nhan vien|ban than|tieu nhan|quy nhan|doi tac"
            + "|nguoi giup do|no boc");
    add(
        "money",
        List.of("TaiBach"),
        false,
        "tiền bạc|tiền|giàu|làm giàu|thu nhập|kiếm tiền|của cải|tích lũy|tiết kiệm|nợ nần"
            + "|trả nợ|hết nợ|phát tài|tài lộc|tài bạch|khá giả|dư dả|túng thiếu|lương"
            + "|chứng khoán|cổ phiếu|cho vay|vay tiền|thua lỗ|lỗ vốn|gỡ lại",
        "tien bac|lam giau|thu nhap|kiem tien|cua cai|tich luy|tiet kiem|no nan|tra no|het no"
            + "|phat tai|tai loc|tai bach|kha gia|du da|giau co|giau khong|co tien|nhieu tien"
            + "|chung khoan|co phieu|cho vay|vay tien|thua lo|lo von|go lai");
    add(
        "career",
        List.of("QuanLoc"),
        false,
        "công việc|sự nghiệp|nghề nghiệp|chỗ làm|nơi làm việc",
        "cong viec|su nghiep|nghe nghiep|cho lam|noi lam viec");
    add(
        "property",
        List.of("DienTrach"),
        false,
        "mua nhà|mua đất|nhà đất|nhà cửa|xây nhà|sửa nhà|bất động sản|căn hộ|chung cư|đất đai"
            + "|mua được nhà|mua được đất|xây được nhà"
            + "|nhà riêng|tậu nhà|có nhà|điền trạch|nhà mới",
        "mua nha|mua dat|nha dat|nha cua|xay nha|sua nha|bat dong san|can ho|chung cu|dat dai"
            + "|mua duoc nha|mua duoc dat|xay duoc nha"
            + "|nha rieng|tau nha|co nha|dien trach|nha moi");
    add(
        "house_move",
        List.of("DienTrach", "ThienDi"),
        false,
        "chuyển nhà|dọn nhà|chuyển chỗ ở|đổi chỗ ở|chuyển về|ra ở riêng",
        "chuyen nha|don nha|chuyen cho o|doi cho o|ra o rieng");
    add(
        "travel_abroad",
        List.of("ThienDi"),
        false,
        "đi xa|làm ăn xa|xuất ngoại|du lịch|đi nước ngoài|nước ngoài|định cư|du học|xuất khẩu lao động"
            + "|đi nhật|đi mỹ|đi úc|đi hàn|đi đức|đi canada|xa quê|lên thành phố|thiên di"
            + "|ra nước ngoài|đi công tác",
        "di xa|lam an xa|xuat ngoai|du lich|di nuoc ngoai|nuoc ngoai|dinh cu|du hoc|xuat khau lao dong"
            + "|di nhat|di my|di uc|di han|di duc|di canada|xa que|len thanh pho|thien di"
            + "|di cong tac|xkld");
    add(
        "study",
        List.of("QuanLoc", "PhuMau"),
        false,
        "học hành|thi cử|thi đại học|thi đậu|thi đỗ|đỗ|đậu|học bổng|bằng cấp|ôn thi|kỳ thi"
            + "|thi tốt nghiệp|học lên|thạc sĩ|tiến sĩ|học vấn|việc học|thi công chức|thi chuyển cấp",
        "hoc hanh|thi cu|thi dai hoc|thi dau|thi do|hoc bong|bang cap|on thi|ky thi"
            + "|thi tot nghiep|hoc len|thac si|tien si|hoc van|viec hoc|thi cong chuc");
    add(
        "parents",
        List.of("PhuMau"),
        false,
        "cha mẹ|bố mẹ|ba mẹ|ba má|bố|mẹ|cha|phụ huynh|ông bà|phụ mẫu|bố chồng|mẹ chồng"
            + "|bố vợ|mẹ vợ|nhà chồng|nhà vợ",
        "cha me|bo me|ba me|ba ma|phu huynh|ong ba|phu mau|bo chong|me chong|bo vo|me vo"
            + "|nha chong|nha vo");
    add(
        "siblings",
        List.of("HuynhDe"),
        false,
        "anh chị|anh em|chị em|anh trai|chị gái|em trai|em gái|anh chị em|huynh đệ",
        "anh chi|anh em|chi em|anh trai|chi gai|em trai|em gai|huynh de");
    add(
        "health",
        List.of("TatAch"),
        false,
        "sức khỏe|khỏe|ốm đau|đau ốm|bệnh tật|tai nạn|thể chất|tinh thần|tật ách|ốm vặt"
            + "|mệt mỏi|stress|căng thẳng|mất ngủ",
        "suc khoe|om dau|dau om|benh tat|tai nan|the chat|tinh than|tat ach|om vat|met moi"
            + "|stress|cang thang|mat ngu");
    add(
        "luck",
        List.of(),
        false,
        "vận hạn|gặp hạn|xui|xui xẻo|đen đủi|may mắn|vận may|vận số|vận khí|sao hạn"
            + "|năm tuổi|tam tai|vận trình|vận năm|tốt hay xấu|hên",
        "van han|gap han|xui|xui xeo|den dui|may man|van may|van so|van khi|sao han|nam tuoi"
            + "|tam tai|van trinh|van nam|tot hay xau|hen xui");
    add(
        "self",
        List.of(),
        false,
        "tính cách|bản thân|số mệnh|số phận|cuộc đời|tương lai|con người tôi|lá số|mệnh"
            + "|điểm mạnh|điểm yếu|hợp nghề|hợp làm|nghề gì|làm nghề",
        "tinh cach|ban than|so menh|so phan|cuoc doi|tuong lai|la so|diem manh|diem yeu"
            + "|hop nghe|hop lam|nghe gi|lam nghe");
  }

  private QuestionIntent() {}

  private static void add(
      String id, List<String> palaces, boolean timing, String accented, String folded) {
    TABLE.add(
        new Entry(
            new Intent(id, List.copyOf(palaces), timing), compile(accented), compile(folded)));
  }

  private static List<Pattern> compile(String alternatives) {
    return List.of(alternatives.split("\\|")).stream().map(p -> word(p)).toList();
  }

  /** Every intent the question names, earliest mention first; {@code question} in any form. */
  public static Match detect(String question) {
    String match = QuestionNormalizer.intentForm(question == null ? "" : question);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    record Hit(Intent intent, int at, int order) {}
    List<Hit> hits = new ArrayList<>();
    for (int i = 0; i < TABLE.size(); i++) {
      Entry e = TABLE.get(i);
      Optional<Integer> at = first(e.accented(), match).or(() -> first(e.folded(), unaccented));
      if (at.isPresent()) {
        hits.add(new Hit(e.intent(), at.get(), i));
      }
    }
    // a life event leads over the relation or area it involves ("chồng ngoại tình" is a breakup,
    // "mẹ giục lấy chồng" a marriage); generic intents (no palaces) lead only when alone
    hits.sort(
        Comparator.comparingInt((Hit h) -> tier(h.intent()))
            .thenComparingInt(Hit::at)
            .thenComparingInt(Hit::order));
    return new Match(hits.stream().map(Hit::intent).toList());
  }

  /** Ids of every intent in the table, in table order (metrics, tests). */
  public static List<String> ids() {
    return TABLE.stream().map(e -> e.intent().id()).toList();
  }

  private static Optional<Integer> first(List<Pattern> patterns, String text) {
    int best = -1;
    for (Pattern p : patterns) {
      Matcher m = p.matcher(text);
      if (m.find() && (best < 0 || m.start() < best)) {
        best = m.start();
      }
    }
    return best < 0 ? Optional.empty() : Optional.of(best);
  }
}

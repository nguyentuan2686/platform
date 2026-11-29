package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.StarPlacement;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The owner-approved main-star stage table (spec §13, approved 2026-11-29): a chính tinh in the
 * topic's own palace moves the tiền, trung and hậu vận scores only where its approved knowledge
 * record says so in plain words ("bắt đầu từ ít mà càng về sau càng sung túc"). Each row cites that
 * record; nothing here is lore of its own. A row keyed with a brightness applies to that
 * brightness; a row without one applies only when the chart gives the star no brightness, as the
 * reading itself then shows that record. A stage moves by at most {@value #CAP} from main stars
 * together.
 */
public final class MainStarStages {

  /** Main stars move a stage by at most this much, together. */
  public static final int CAP = 2;

  /**
   * One row: the cited record, the star's place in a sentence ({@code gist} is the record's timing
   * claim, shortened) and the points per stage.
   */
  public record Row(String recordKey, String gist, int tien, int trung, int hau) {

    int points(LifeStageVerdict.Stage stage) {
      return switch (stage) {
        case TIEN_VAN -> tien;
        case TRUNG_VAN -> trung;
        case HAU_VAN -> hau;
      };
    }
  }

  private static final String S = "tuvi:star=";

  public static final List<Row> ROWS =
      List.of(
          new Row(
              S + "ThienDong:palace=TaiBach:brightness=Mieu",
              "bắt đầu từ ít, càng về sau càng sung túc",
              -1,
              0,
              2),
          new Row(S + "ThienDong:palace=TaiBach:brightness=Ham", "tiền đến muộn mà bền", -1, 0, 1),
          new Row(S + "ThienDong:palace=TaiBach", "chậm mà chắc, càng về sau càng khá", -1, 0, 1),
          new Row(
              S + "LiemTrinh:palace=TaiBach:brightness=Ham",
              "khó trước dễ sau, về sau tài chính thông dần",
              -1,
              0,
              1),
          new Row(
              S + "ThaiDuong:palace=QuanLoc:brightness=Ham",
              "vất vả trước rồi mới được nhìn nhận",
              -1,
              0,
              1),
          new Row(S + "LiemTrinh:palace=QuanLoc:brightness=Mieu", "uy quyền đến sớm", 1, 0, 0),
          new Row(S + "ThienLuong:palace=QuanLoc:brightness=Vuong", "được tín nhiệm sớm", 1, 0, 0),
          new Row(
              S + "ThamLang:palace=PhuThe:brightness=Mieu",
              "duyên hợp đến muộn một chút",
              -1,
              1,
              0),
          new Row(
              S + "ThaiDuong:palace=PhuThe:brightness=Mieu",
              "duyên đẹp khi cả hai đã vững",
              0,
              1,
              0),
          new Row(
              S + "ThatSat:palace=PhuThe:brightness=Dac",
              "va chạm lúc đầu, về sau dễ hiểu nhau hơn",
              -1,
              0,
              1),
          new Row(
              S + "ThatSat:palace=PhuThe",
              "nhiều thử thách lúc đầu, hợp cưới khi cả hai đã vững",
              -1,
              1,
              0),
          new Row(
              S + "PhaQuan:palace=PhuThe:brightness=Ham",
              "chông chênh rõ hơn ở thời trẻ",
              -1,
              0,
              0),
          new Row(
              S + "PhaQuan:palace=PhuThe", "đổi thay nhất là thời trẻ, vững dần về sau", -1, 0, 1),
          new Row(S + "VuKhuc:palace=PhuThe", "lập gia đình không quá sớm thì hợp", -1, 1, 0),
          new Row(S + "ThaiDuong:palace=Menh:brightness=Ham", "làm trước hưởng sau", -1, 0, 1),
          new Row(
              S + "VuKhuc:palace=Menh:brightness=Vuong",
              "thời trẻ tất bật, nền móng đỡ rất lâu về sau",
              -1,
              0,
              1),
          new Row(S + "VuKhuc:palace=Menh", "thời trẻ vất vả, càng về sau càng vững", -1, 0, 1),
          new Row(
              S + "ThienDong:palace=Menh:brightness=Dac",
              "càng về sau lòng càng nhẹ nhõm",
              -1,
              0,
              1),
          new Row(
              S + "ThatSat:palace=Menh:brightness=Dac", "vất vả ban đầu thành vốn quý", -1, 0, 1),
          // the owner took this weaker row too: persistence that pays off later
          new Row(
              S + "ThienCo:palace=Menh:brightness=Dac",
              "bền một chỗ đủ lâu thì thành người được việc",
              0,
              0,
              1));

  private static final Map<String, Row> BY_KEY =
      ROWS.stream().collect(Collectors.toUnmodifiableMap(Row::recordKey, Function.identity()));

  private static final Map<String, String> BRIGHTNESS_VI =
      Map.of("Mieu", "miếu", "Vuong", "vượng", "Dac", "đắc", "Binh", "bình", "Ham", "hãm");

  private MainStarStages() {}

  /** The row of {@code star} in the palace {@code palaceKey}, if the table has one. */
  public static Optional<Row> row(StarPlacement star, String palaceKey) {
    String key = S + star.key() + ":palace=" + palaceKey;
    return Optional.ofNullable(
        BY_KEY.get(star.brightness() == null ? key : key + ":brightness=" + star.brightness()));
  }

  /** {@code Thiên Đồng miếu ở cung Tài Bạch (bắt đầu từ ít, ...)}. */
  static String fact(StarPlacement star, String palaceVi, Row row) {
    String bright =
        star.brightness() == null ? "" : " " + BRIGHTNESS_VI.getOrDefault(star.brightness(), "");
    return star.nameVi() + bright + " ở cung " + palaceVi + " (" + row.gist() + ")";
  }
}

package dev.platform.reading.tuvi.domain.number;

import java.util.List;

/** Can chi of a lunar year on the 60-year Giáp Tý cycle and its nạp âm (spec §5.2). */
public final class NapAm {

  private static final List<String> CAN =
      List.of("Giáp", "Ất", "Bính", "Đinh", "Mậu", "Kỷ", "Canh", "Tân", "Nhâm", "Quý");

  private static final List<String> CHI =
      List.of("Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi");

  private record Entry(String name, String key, String image, Element element) {}

  /** One entry per pair of years, starting at Giáp Tý / Ất Sửu. */
  private static final List<Entry> TABLE =
      List.of(
          new Entry("Hải Trung Kim", "HaiTrungKim", "vàng dưới đáy biển", Element.KIM),
          new Entry("Lư Trung Hỏa", "LuTrungHoa", "lửa trong lò", Element.HOA),
          new Entry("Đại Lâm Mộc", "DaiLamMoc", "cây giữa rừng lớn", Element.MOC),
          new Entry("Lộ Bàng Thổ", "LoBangTho", "đất ven đường", Element.THO),
          new Entry("Kiếm Phong Kim", "KiemPhongKim", "vàng ở mũi kiếm", Element.KIM),
          new Entry("Sơn Đầu Hỏa", "SonDauHoa", "lửa trên đỉnh núi", Element.HOA),
          new Entry("Giản Hạ Thủy", "GianHaThuy", "nước dưới khe", Element.THUY),
          new Entry("Thành Đầu Thổ", "ThanhDauTho", "đất trên tường thành", Element.THO),
          new Entry("Bạch Lạp Kim", "BachLapKim", "vàng trong sáp nến", Element.KIM),
          new Entry("Dương Liễu Mộc", "DuongLieuMoc", "cành dương liễu", Element.MOC),
          new Entry("Tuyền Trung Thủy", "TuyenTrungThuy", "nước giữa mạch suối", Element.THUY),
          new Entry("Ốc Thượng Thổ", "OcThuongTho", "đất trên mái nhà", Element.THO),
          new Entry("Tích Lịch Hỏa", "TichLichHoa", "lửa sấm sét", Element.HOA),
          new Entry("Tùng Bách Mộc", "TungBachMoc", "cây tùng cây bách", Element.MOC),
          new Entry("Trường Lưu Thủy", "TruongLuuThuy", "dòng nước chảy dài", Element.THUY),
          new Entry("Sa Trung Kim", "SaTrungKim", "vàng lẫn trong cát", Element.KIM),
          new Entry("Sơn Hạ Hỏa", "SonHaHoa", "lửa dưới chân núi", Element.HOA),
          new Entry("Bình Địa Mộc", "BinhDiaMoc", "cây giữa đồng bằng", Element.MOC),
          new Entry("Bích Thượng Thổ", "BichThuongTho", "đất trên vách nhà", Element.THO),
          new Entry("Kim Bạch Kim", "KimBachKim", "vàng dát mỏng", Element.KIM),
          new Entry("Phú Đăng Hỏa", "PhuDangHoa", "lửa ngọn đèn", Element.HOA),
          new Entry("Thiên Hà Thủy", "ThienHaThuy", "nước mưa từ trời", Element.THUY),
          new Entry("Đại Trạch Thổ", "DaiTrachTho", "đất quanh đầm lớn", Element.THO),
          new Entry("Thoa Xuyến Kim", "ThoaXuyenKim", "vàng làm trâm, vòng", Element.KIM),
          new Entry("Tang Đố Mộc", "TangDoMoc", "cây dâu nuôi tằm", Element.MOC),
          new Entry("Đại Khê Thủy", "DaiKheThuy", "nước khe lớn", Element.THUY),
          new Entry("Sa Trung Thổ", "SaTrungTho", "đất pha cát", Element.THO),
          new Entry("Thiên Thượng Hỏa", "ThienThuongHoa", "lửa trên trời", Element.HOA),
          new Entry("Thạch Lựu Mộc", "ThachLuuMoc", "cây lựu mọc trên đá", Element.MOC),
          new Entry("Đại Hải Thủy", "DaiHaiThuy", "nước biển cả", Element.THUY));

  private NapAm() {}

  public static String canChi(int lunarYear) {
    return CAN.get(Math.floorMod(lunarYear - 4, 10))
        + " "
        + CHI.get(Math.floorMod(lunarYear - 4, 12));
  }

  public static String name(int lunarYear) {
    return entry(lunarYear).name();
  }

  /** ASCII key of the nạp âm, e.g. {@code SonDauHoa} (knowledge key {@code tuvi:napam=<key>}). */
  public static String key(int lunarYear) {
    return entry(lunarYear).key();
  }

  /** Short image of the nạp âm, e.g. {@code lửa trên đỉnh núi}. */
  public static String image(int lunarYear) {
    return entry(lunarYear).image();
  }

  public static Element element(int lunarYear) {
    return entry(lunarYear).element();
  }

  private static Entry entry(int lunarYear) {
    return TABLE.get(Math.floorMod(lunarYear - 4, 60) / 2);
  }
}

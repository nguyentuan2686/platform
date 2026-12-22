package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.folk.FolkAgeOmens;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The prompt line of the folk age omens for one year: {@code HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:
 * tuổi Tuất gặp năm Mùi: hình Thái Tuế, phá Thái Tuế; không gặp Tam Tai (...); sao chiếu mệnh: Kế
 * Đô; hạn: Địa Võng. Chỉ nói như cách xem tuổi dân gian.} It names the birth branch (the chart
 * implies it), never an age or a birth year (plan ruling Q3). Served only while the folk part is on
 * ({@code tuvi:folk=Intro} approved).
 */
public final class FolkLines {

  /** Opens the line; {@link FolkGrounding} looks for lines that start with it. */
  public static final String HEADER = "HẠN THEO TUỔI (DÂN GIAN) NĂM";

  private FolkLines() {}

  /**
   * The line for {@code year} (the asked calendar year). When the year's layer is still the
   * previous lunar year (asked before Tết), the line says which lunar year it is. {@code
   * withKimLau}: a wedding or house question about the asker's own chart; {@code withHoangOc}: a
   * house question about it.
   */
  public static String line(FolkAgeOmens o, int year, boolean withKimLau, boolean withHoangOc) {
    StringBuilder sb = new StringBuilder(HEADER).append(' ').append(year).append(": ");
    sb.append("tuổi ").append(o.birthChi().vi()).append(" gặp năm ").append(o.yearChi().vi());
    if (o.viewLunarYear() != year) {
      sb.append(" (trước Tết, vẫn là năm âm lịch ").append(o.viewLunarYear()).append(')');
    }
    sb.append(": ").append(thaiTue(o.thaiTue()));
    sb.append("; ")
        .append(
            o.tamTai()
                .map(t -> "Tam Tai " + t.position().vi() + " (" + years(t.years()) + ")")
                .orElseGet(
                    () ->
                        "không gặp Tam Tai (ba năm Tam Tai kế tiếp: "
                            + years(o.tamTaiRun())
                            + ")"));
    o.sao().ifPresent(s -> sb.append("; sao chiếu mệnh: ").append(s.vi()));
    o.han().ifPresent(h -> sb.append("; hạn: ").append(h.vi()));
    if (withKimLau) {
      sb.append("; Kim Lâu theo tuổi của con: ")
          .append(o.kimLau().map(k -> "phạm " + k.vi()).orElse("không phạm"));
    }
    if (withHoangOc) {
      o.hoangOc()
          .ifPresent(
              h -> sb.append("; Hoang Ốc: ").append(h.vi()).append(h.bad() ? " (xấu)" : " (tốt)"));
    }
    return sb.append(". Chỉ nói như cách xem tuổi dân gian.").toString();
  }

  private static String thaiTue(List<ThaiTueRelation> relations) {
    return relations.isEmpty()
        ? "không phạm Thái Tuế"
        : relations.stream().map(ThaiTueRelation::vi).collect(Collectors.joining(", "));
  }

  private static String years(List<Integer> years) {
    return years.stream().map(String::valueOf).collect(Collectors.joining(", "));
  }
}

package dev.platform.reading.tuvi.domain.trait;

import static dev.platform.reading.tuvi.domain.trait.TraitTag.*;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.StarPlacement;
import dev.platform.reading.tuvi.domain.trait.TraitSummary.Reason;
import dev.platform.reading.tuvi.domain.trait.TraitSummary.Source;
import dev.platform.reading.tuvi.domain.trait.TraitSummary.Summary;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TraitSummaryTest {

  static Chart chart(int n) {
    return ChartFixture.load("/verdict/chart-" + n + ".json");
  }

  static Summary summary(Chart c) {
    return TraitSummary.of(c).orElseThrow();
  }

  static List<String> facts(Summary s) {
    return s.reasons().stream().map(Reason::factVi).toList();
  }

  static StarPlacement star(String key, String nameVi, String brightness, String mutagen) {
    return new StarPlacement(key, nameVi, brightness, mutagen);
  }

  /** {@code base} with Mệnh's stars and marks replaced and the Thân palace set. */
  static Chart withMenh(
      Chart base,
      List<StarPlacement> major,
      List<StarPlacement> minor,
      boolean tuan,
      boolean triet,
      String than) {
    Palace m = base.palace("Menh");
    List<Palace> palaces = new ArrayList<>();
    for (Palace p : base.palaces()) {
      palaces.add(
          p.key().equals("Menh")
              ? new Palace(
                  m.key(),
                  m.nameVi(),
                  m.branch(),
                  m.isBody(),
                  m.decade(),
                  major,
                  minor,
                  false,
                  false)
              : p);
    }
    List<String> tuanList = new ArrayList<>(base.tuan());
    tuanList.remove(m.branch());
    if (tuan) {
      tuanList.add(m.branch());
    }
    List<String> trietList = new ArrayList<>(base.triet());
    trietList.remove(m.branch());
    if (triet) {
      trietList.add(m.branch());
    }
    return new Chart(base.cucNameVi(), than, tuanList, trietList, palaces, base.lunarBirthYear());
  }

  /** {@code base} with one palace's major stars replaced. */
  static Chart withMajor(Chart base, String palaceKey, List<StarPlacement> major) {
    List<Palace> palaces = new ArrayList<>();
    for (Palace p : base.palaces()) {
      palaces.add(
          p.key().equals(palaceKey)
              ? new Palace(
                  p.key(),
                  p.nameVi(),
                  p.branch(),
                  p.isBody(),
                  p.decade(),
                  major,
                  p.minor(),
                  p.tuan(),
                  p.triet())
              : p);
    }
    return new Chart(
        base.cucNameVi(),
        base.thanPalace(),
        base.tuan(),
        base.triet(),
        palaces,
        base.lunarBirthYear());
  }

  static Chart withYear(Chart base, int lunarYear) {
    return new Chart(
        base.cucNameVi(), base.thanPalace(), base.tuan(), base.triet(), base.palaces(), lunarYear);
  }

  @Test
  void chart_1_empty_menh_borrows_thien_di_and_keeps_the_napam_lead() {
    Summary s = summary(chart(1));
    assertThat(s.lead()).contains(HOA_NHA);
    assertThat(s.contrast()).isEmpty();
    assertThat(s.strengths()).containsExactly(HOA_NHA, NGAY_THANG);
    assertThat(s.weakness()).contains(TU_AI);
    assertThat(facts(s))
        .containsExactly(
            "Mệnh không chính tinh, mượn Thái Dương, Cự Môn ở Thiên Di",
            "Thân cư Thiên Di có Thái Dương, Cự Môn",
            "mệnh Lộ Bàng Thổ (đất ven đường)");
  }

  @Test
  void chart_2_thien_tuong_ham() {
    Summary s = summary(chart(2));
    assertThat(s.lead()).contains(DIEM_TINH);
    assertThat(s.strengths()).containsExactly(DIEM_TINH, BEN_BI);
    assertThat(s.weakness()).contains(CA_NE);
    assertThat(facts(s))
        .containsExactly(
            "Thiên Tướng hãm ở Mệnh",
            "mệnh Hải Trung Kim (vàng dưới đáy biển)",
            "Thân cư Phúc Đức có Tử Vi, Thất Sát");
  }

  @Test
  void chart_3_pha_quan_ham_and_equal_opposites_drop_both() {
    Summary s = summary(chart(3));
    assertThat(s.lead()).contains(NE_NEP);
    assertThat(s.strengths()).containsExactly(NE_NEP, CO_UY);
    assertThat(s.weakness()).contains(LIEU_LINH);
    assertThat(s.strengths()).doesNotContain(LINH_HOAT);
    assertThat(facts(s))
        .containsExactly(
            "Phá Quân hãm ở Mệnh",
            "mệnh Thành Đầu Thổ (đất trên tường thành)",
            "Thân cư Phu Thê có Tử Vi");
  }

  @Test
  void three_fixture_charts_have_three_different_weaknesses() {
    assertThat(List.of(summary(chart(1)), summary(chart(2)), summary(chart(3))))
        .extracting(s -> s.weakness().orElseThrow())
        .doesNotHaveDuplicates();
  }

  @Test
  void a_weakness_lead_comes_with_two_strengths_and_another_weakness() {
    // 1994 Sơn Đầu Hỏa (lead nóng tính) with Thiên Tướng đắc at Mệnh: the owner's example
    Chart c =
        withMenh(
            withYear(chart(2), 1994),
            List.of(star("ThienTuong", "Thiên Tướng", "Dac", null)),
            List.of(),
            false,
            false,
            "PhucDuc");
    Summary s = summary(c);
    assertThat(s.lead()).contains(NONG_TINH);
    assertThat(s.contrast()).isEmpty();
    assertThat(s.strengths()).containsExactly(NE_NEP, NHAN_HAU);
    assertThat(s.weakness()).contains(CA_NE);
    assertThat(facts(s)).contains("mệnh Sơn Đầu Hỏa (lửa trên đỉnh núi)");
  }

  @Test
  void a_star_trait_opposite_to_the_lead_becomes_a_contrast_not_a_cancel() {
    // Thiên Phủ đắc gives điềm tĩnh 3 while the nạp âm's lead is nóng tính
    Chart c =
        withMenh(
            withYear(chart(2), 1994),
            List.of(star("ThienPhu", "Thiên Phủ", "Dac", null)),
            List.of(),
            false,
            false,
            "PhucDuc");
    Summary s = summary(c);
    assertThat(s.lead()).contains(NONG_TINH);
    assertThat(s.contrast()).contains(DIEM_TINH);
    assertThat(s.strengths()).containsExactly(CHU_DAO);
    assertThat(s.weakness()).isEmpty();
    assertThat(facts(s))
        .contains("Thiên Phủ đắc địa ở Mệnh", "mệnh Sơn Đầu Hỏa (lửa trên đỉnh núi)");
  }

  @Test
  void the_napam_is_always_among_the_reasons() {
    List<TraitSummary.Contribution> in =
        List.of(
            new TraitSummary.Contribution(QUYET_DOAN, Source.MENH_STAR, "sao A", 5),
            new TraitSummary.Contribution(NHAN_HAU, Source.TUHOA, "hóa B", 4),
            new TraitSummary.Contribution(CA_NE, Source.BORROWED, "mượn C", 3),
            new TraitSummary.Contribution(DIEM_TINH, Source.NAPAM, "nạp âm D", 2));
    Summary s = TraitSummary.choose(in, Optional.of(DIEM_TINH)).orElseThrow();
    assertThat(facts(s)).hasSize(3).contains("nạp âm D", "sao A");
  }

  @Test
  void two_stars_with_an_opposite_to_the_lead_contrast_and_cap_reasons_at_three() {
    Chart c =
        withMenh(
            chart(2),
            List.of(
                star("ThatSat", "Thất Sát", "Mieu", null),
                star("ThienTuong", "Thiên Tướng", "Ham", null)),
            List.of(),
            false,
            false,
            "PhucDuc");
    Summary s = summary(c);
    // nóng tính of Thất Sát (3, plus 1 from Thân) meets the Hải Trung Kim lead điềm tĩnh
    assertThat(s.contrast()).contains(NONG_TINH);
    assertThat(s.strengths()).containsExactly(BEN_BI);
    assertThat(s.reasons()).hasSizeLessThanOrEqualTo(3);
    assertThat(facts(s))
        .contains("Thất Sát miếu ở Mệnh", "mệnh Hải Trung Kim (vàng dưới đáy biển)");
  }

  @Test
  void empty_menh_and_empty_thien_di_uses_napam_and_linh_hoat() {
    Chart c =
        withMajor(
            withMenh(chart(2), List.of(), List.of(), false, false, "Menh"), "ThienDi", List.of());
    Summary s = summary(c);
    // Hải Trung Kim: diem_tinh 2 (lead), ben_bi 2, khep_kin 2; borrowed linh_hoat 2
    assertThat(s.strengths()).containsExactly(DIEM_TINH, BEN_BI);
    assertThat(s.weakness()).contains(KHEP_KIN);
    assertThat(facts(s)).containsExactly("mệnh Hải Trung Kim (vàng dưới đáy biển)");
  }

  @Test
  void than_cu_menh_adds_one_without_a_second_reason() {
    Chart c =
        withMenh(
            chart(2),
            List.of(star("ThienTuong", "Thiên Tướng", "Ham", null)),
            List.of(),
            false,
            false,
            "Menh");
    Summary s = summary(c);
    // nhan_hau and ne_nep 2 + 1 = 3 beat ben_bi 2 for the slot beside the lead
    assertThat(s.strengths()).containsExactly(DIEM_TINH, NE_NEP);
    assertThat(facts(s))
        .containsExactly("Thiên Tướng hãm ở Mệnh", "mệnh Hải Trung Kim (vàng dưới đáy biển)");
  }

  @Test
  void tuan_and_triet_count_chin_muon_once_and_mute_star_strengths() {
    Chart c =
        withMenh(
            chart(2),
            List.of(star("ThienCo", "Thiên Cơ", "Dac", null)),
            List.of(),
            true,
            true,
            "Menh");
    // Thiên Cơ đắc + Thân cư Mệnh − mark: nhanh_tri, sau_sac 3 + 1 − 1 = 3; chin_muon once
    List<TraitSummary.Contribution> all = TraitSummary.contributions(c);
    assertThat(all)
        .filteredOn(x -> x.tag() == CHIN_MUON)
        .singleElement()
        .satisfies(
            x -> {
              assertThat(x.points()).isEqualTo(2);
              assertThat(x.factVi()).isEqualTo("Mệnh gặp Tuần và Triệt");
            });
    assertThat(all.stream().filter(x -> x.tag() == NHANH_TRI).mapToInt(x -> x.points()).sum())
        .isEqualTo(3);
    // thay_doi 3 cancels ben_bi 2 down to 1; khep_kin (nạp âm) beats chin_muon (mark) on a tie
    Summary s = summary(c);
    assertThat(s.strengths()).containsExactly(DIEM_TINH, NHANH_TRI);
    assertThat(s.weakness()).contains(KHEP_KIN);
  }

  @Test
  void hoa_ky_at_menh_scores_hay_lo_three() {
    Chart c =
        withMenh(
            chart(2),
            List.of(star("ThienTuong", "Thiên Tướng", "Dac", null)),
            List.of(star("VanXuong", "Văn Xương", null, "Ky")),
            false,
            false,
            "PhucDuc");
    // ca_ne 3 vs hay_lo 3: the Mệnh star wins the tie over the mutagen
    assertThat(summary(c).weakness()).contains(CA_NE);
    assertThat(TraitSummary.contributions(c))
        .contains(new TraitSummary.Contribution(HAY_LO, Source.TUHOA, "Mệnh có Hóa Kỵ", 3));
  }

  @Test
  void join_vi() {
    assertThat(TraitSummary.joinVi(List.of("a"))).isEqualTo("a");
    assertThat(TraitSummary.joinVi(List.of("a", "b"))).isEqualTo("a và b");
    assertThat(TraitSummary.joinVi(List.of("a", "b", "c"))).isEqualTo("a, b và c");
    assertThat(TraitSummary.joinVi(List.of())).isEmpty();
  }

  @Test
  void without_a_lead_nothing_below_the_threshold_qualifies() {
    assertThat(TraitSummary.choose(List.of(), Optional.empty())).isEqualTo(Optional.empty());
    Summary one =
        TraitSummary.choose(
                List.of(new TraitSummary.Contribution(BEN_BI, Source.NAPAM, "f", 2)),
                Optional.empty())
            .orElseThrow();
    assertThat(one.strengths()).containsExactly(BEN_BI);
    assertThat(one.weakness()).isEmpty();
    assertThat(
            TraitSummary.choose(
                List.of(new TraitSummary.Contribution(BEN_BI, Source.THAN, "f", 1)),
                Optional.empty()))
        .isEmpty();
  }
}

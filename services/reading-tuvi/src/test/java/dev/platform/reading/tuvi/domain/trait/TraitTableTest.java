package dev.platform.reading.tuvi.domain.trait;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.reading.tuvi.domain.KeyCatalog;
import dev.platform.reading.tuvi.domain.number.NapAm;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TraitTableTest {

  private static Set<String> napAmKeys() {
    Set<String> keys = new HashSet<>();
    for (int y = 1984; y < 2044; y++) {
      keys.add(NapAm.key(y));
    }
    return keys;
  }

  private static void assertShape(TraitTable.Traits t) {
    assertThat(t.strengths()).hasSize(2).allMatch(TraitTag::strength).doesNotHaveDuplicates();
    assertThat(t.weakness().strength()).isFalse();
  }

  @Test
  void every_major_star_and_every_napam_has_two_strengths_and_one_weakness() {
    KeyCatalog.MAJOR_STARS.forEach(s -> assertShape(TraitTable.star(s)));
    assertThat(napAmKeys()).hasSize(30).allSatisfy(k -> assertShape(TraitTable.napAm(k)));
  }

  @Test
  void thirty_tags_sixteen_strengths_first() {
    List<TraitTag> all = List.of(TraitTag.values());
    assertThat(all).hasSize(30);
    assertThat(all.subList(0, 16)).allMatch(TraitTag::strength);
    assertThat(all.subList(16, 30)).noneMatch(TraitTag::strength);
    assertThat(TraitTag.QUYET_DOAN.key()).isEqualTo("quyet_doan");
  }

  @Test
  void opposites_are_symmetric_and_cross_kind() {
    int pairs = 0;
    for (TraitTag t : TraitTag.values()) {
      if (t.opposite().isPresent()) {
        pairs++;
        TraitTag o = t.opposite().get();
        assertThat(o.opposite()).isEqualTo(Optional.of(t));
        assertThat(o.strength()).isNotEqualTo(t.strength());
      }
    }
    assertThat(pairs).isEqualTo(14);
  }

  @Test
  void ca_ne_is_not_over_assigned() {
    Set<String> sources = new HashSet<>();
    KeyCatalog.MAJOR_STARS.stream()
        .filter(s -> TraitTable.star(s).weakness() == TraitTag.CA_NE)
        .forEach(sources::add);
    napAmKeys().stream()
        .filter(k -> TraitTable.napAm(k).weakness() == TraitTag.CA_NE)
        .forEach(sources::add);
    assertThat(sources).containsExactlyInAnyOrder("ThienTuong", "LoBangTho", "TangDoMoc");
    assertThat(TraitTable.star("ThaiDuong").weakness()).isEqualTo(TraitTag.TU_AI);
  }

  @Test
  void every_napam_lead_is_one_of_its_own_tags() {
    for (String k : napAmKeys()) {
      TraitTable.Traits t = TraitTable.napAm(k);
      TraitTag lead = TraitTable.napAmLead(k);
      assertThat(lead).as(k).isIn(t.strengths().get(0), t.strengths().get(1), t.weakness());
    }
    assertThat(TraitTable.napAmLead("SonDauHoa")).isEqualTo(TraitTag.NONG_TINH);
    assertThat(TraitTable.napAmLead("HaiTrungKim")).isEqualTo(TraitTag.DIEM_TINH);
  }

  @Test
  void brightness_rule() {
    assertThat(TraitTable.brightnessDelta("Mieu", true)).isEqualTo(1);
    assertThat(TraitTable.brightnessDelta("Vuong", false)).isZero();
    assertThat(TraitTable.brightnessDelta("Dac", true)).isZero();
    assertThat(TraitTable.brightnessDelta("Binh", true)).isEqualTo(-1);
    assertThat(TraitTable.brightnessDelta("Ham", true)).isEqualTo(-1);
    assertThat(TraitTable.brightnessDelta("Ham", false)).isEqualTo(1);
    assertThat(TraitTable.brightnessDelta(null, true)).isZero();
  }

  @Test
  void unknown_keys_are_rejected() {
    assertThatThrownBy(() -> TraitTable.star("KinhDuong"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> TraitTable.napAm("Nope")).isInstanceOf(IllegalArgumentException.class);
  }
}

package dev.platform.findsvc.domain.place;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.findsvc.adapter.out.catalog.ProvinceCatalogJson;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ProvinceCatalogTest {

  static final ProvinceCatalog CATALOG = ProvinceCatalogJson.load(JsonMapper.builder().build());

  @Test
  void has_34_new_and_63_old_provinces() {
    assertThat(CATALOG.provinces()).hasSize(34);
    assertThat(CATALOG.oldProvinces()).hasSize(63);
  }

  @Test
  void every_old_province_points_at_an_existing_new_one() {
    for (var old : CATALOG.oldProvinces()) {
      assertThat(CATALOG.byCode(old.newCode())).as(old.code()).isPresent();
    }
  }

  @Test
  void merged_from_covers_every_old_code_exactly_once() {
    var seen = new ArrayList<String>();
    for (var p : CATALOG.provinces()) {
      seen.addAll(p.mergedFrom());
      for (var oldCode : p.mergedFrom()) {
        assertThat(CATALOG.oldByCode(oldCode).orElseThrow().newCode()).isEqualTo(p.code());
      }
    }
    var all = CATALOG.oldProvinces().stream().map(OldProvince::code).toList();
    assertThat(seen).hasSize(63).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(all);
    assertThat(new HashSet<>(all)).hasSize(63);
  }

  @Test
  void eleven_provinces_are_unchanged() {
    var unchanged =
        CATALOG.provinces().stream().filter(p -> p.mergedFrom().equals(List.of(p.code()))).count();
    assertThat(unchanged).isEqualTo(11);
  }

  @Test
  void an_old_province_finds_its_new_home_first() {
    var hits = CATALOG.search("vinh phuc", 10);

    assertThat(hits).isNotEmpty();
    assertThat(hits.getFirst().old()).isTrue();
    assertThat(hits.getFirst().code()).isEqualTo("vinh-phuc");
    assertThat(hits.getFirst().newCode()).isEqualTo("phu-tho");
    assertThat(hits.getFirst().newName()).isEqualTo("Phú Thọ");
  }

  @Test
  void ho_chi_minh_is_found_by_its_aliases() {
    for (var q : List.of("tphcm", "tp hcm", "hcm", "Sài Gòn", "saigon", "hồ chí minh")) {
      var hits = CATALOG.search(q, 5);
      assertThat(hits).as(q).isNotEmpty();
      assertThat(hits.getFirst().newCode()).as(q).isEqualTo("ho-chi-minh");
    }
  }

  @Test
  void vung_tau_and_binh_duong_resolve_to_ho_chi_minh() {
    assertThat(CATALOG.search("vung tau", 3).getFirst().newCode()).isEqualTo("ho-chi-minh");
    assertThat(CATALOG.search("brvt", 3).getFirst().code()).isEqualTo("ba-ria-vung-tau");
    assertThat(CATALOG.search("binh duong", 3).getFirst().newCode()).isEqualTo("ho-chi-minh");
  }

  @Test
  void other_common_aliases_work() {
    assertThat(CATALOG.search("hn", 3).getFirst().code()).isEqualTo("ha-noi");
    assertThat(CATALOG.search("dn", 3).getFirst().code()).isEqualTo("da-nang");
    assertThat(CATALOG.search("thua thien hue", 3).getFirst().newCode()).isEqualTo("hue");
    assertThat(CATALOG.search("dac lac", 3).getFirst().code()).isEqualTo("dak-lak");
    assertThat(CATALOG.search("dak nong", 3).getFirst().newCode()).isEqualTo("lam-dong");
  }

  @Test
  void empty_query_lists_the_34_new_provinces() {
    var hits = CATALOG.search("", 100);

    assertThat(hits).hasSize(34);
    assertThat(hits).noneMatch(ProvinceMatch::old);
  }

  @Test
  void limit_caps_the_result_and_unknown_query_is_empty() {
    assertThat(CATALOG.search("", 5)).hasSize(5);
    assertThat(CATALOG.search("zzzz", 5)).isEmpty();
  }

  @Test
  void a_province_is_listed_once_even_when_it_is_in_both_lists() {
    var hits = CATALOG.search("ha noi", 20);

    assertThat(hits.stream().filter(h -> h.code().equals("ha-noi"))).hasSize(1);
    assertThat(hits.getFirst().old()).isFalse();
  }

  @Test
  void lookup_by_code() {
    assertThat(CATALOG.byCode("phu-tho").orElseThrow().name()).isEqualTo("Phú Thọ");
    assertThat(CATALOG.byCode("vinh-phuc")).isEmpty();
    assertThat(CATALOG.oldByCode("vinh-phuc").orElseThrow().newCode()).isEqualTo("phu-tho");
    assertThat(CATALOG.oldByCode("nowhere")).isEmpty();
  }
}

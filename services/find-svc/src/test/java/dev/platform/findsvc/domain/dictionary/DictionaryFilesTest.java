package dev.platform.findsvc.domain.dictionary;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.findsvc.adapter.out.catalog.DictionaryJson;
import dev.platform.findsvc.domain.text.VietnameseText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DictionaryFilesTest {

  static final Dictionary DICT = DictionaryJson.load(JsonMapper.builder().build()).dictionary();

  private static List<Entry> flat(Dictionary d) {
    var all = new ArrayList<Entry>();
    all.addAll(d.placeTypes());
    all.addAll(d.colors());
    all.addAll(d.materials());
    for (var s : d.species()) {
      all.add(new Entry(s.code(), s.label(), s.synonyms(), null, List.of()));
      all.addAll(s.breeds());
    }
    for (var t : d.topics()) {
      all.add(new Entry(t.code(), t.label(), t.synonyms(), null, List.of()));
      for (var sub : t.subtopics()) {
        all.add(new Entry(sub.code(), sub.label(), sub.synonyms(), null, List.of()));
      }
    }
    return all;
  }

  @Test
  void codes_are_unique_per_file_and_dotted_lowercase_ascii() {
    var files =
        Map.of(
            "items", DICT.itemCategories(),
            "places", DICT.placeTypes(),
            "colors", DICT.colors(),
            "materials", DICT.materials());
    files.forEach(
        (name, entries) -> {
          var seen = new HashSet<String>();
          for (var e : entries) {
            assertThat(seen.add(e.code())).as(name + " duplicate " + e.code()).isTrue();
          }
        });
    var all = new HashSet<String>();
    for (var e : flat(DICT)) {
      assertThat(e.code()).matches("[a-z0-9_]+(\\.[a-z0-9_]+)*");
      assertThat(all.add(e.code())).as("global duplicate " + e.code()).isTrue();
    }
  }

  @Test
  void item_synonyms_are_unique_after_normalization() {
    Map<String, String> owner = new HashMap<>();
    for (var e : DICT.itemCategories()) {
      for (var s : e.synonyms()) {
        var n = VietnameseText.normalize(s);
        var prev = owner.put(n, e.code());
        assertThat(prev == null || prev.equals(e.code()))
            .as("'" + n + "' in both " + prev + " and " + e.code())
            .isTrue();
      }
    }
  }

  @Test
  void every_synonym_label_and_group_is_valid() {
    var groups =
        Set.of(
            "DOCUMENT",
            "WALLET_BAG",
            "KEYS",
            "ELECTRONICS",
            "JEWELRY_WATCH",
            "VEHICLE",
            "PERSONAL",
            "CHILD",
            "OTHER");
    var everything = new ArrayList<>(flat(DICT));
    everything.addAll(DICT.itemCategories());
    for (var e : everything) {
      assertThat(e.label()).as(e.code()).isNotBlank();
      assertThat(e.synonyms()).as(e.code()).isNotEmpty();
      for (var s : e.synonyms()) {
        assertThat(VietnameseText.normalize(s)).as(e.code() + " synonym '" + s + "'").isNotEmpty();
      }
    }
    for (var e : DICT.itemCategories()) {
      assertThat(groups).as(e.code()).contains(e.group());
    }
  }

  @Test
  void every_related_code_exists() {
    var codes = new HashSet<String>();
    DICT.itemCategories().forEach(e -> codes.add(e.code()));
    for (var e : DICT.itemCategories()) {
      for (var r : e.related()) {
        assertThat(codes).as(e.code() + " related " + r).contains(r);
      }
    }
  }

  @Test
  void spec_examples_are_covered() {
    var examples =
        List.of(
            "cccd",
            "can cuoc",
            "cmnd",
            "bang lai",
            "the sinh vien",
            "ho chieu",
            "the ngan hang",
            "ca vet",
            "vi",
            "bop",
            "chia khoa",
            "dien thoai",
            "laptop",
            "tai nghe",
            "dong ho",
            "kinh",
            "xe may",
            "xe dap",
            "truong",
            "dai hoc",
            "cong vien",
            "ho",
            "sieu thi",
            "tttm",
            "ben xe",
            "ga",
            "san bay",
            "benh vien",
            "duong",
            "pho",
            "cau",
            "nga tu",
            "chung cu",
            "ky tuc xa",
            "nha tho",
            "chua",
            "quan ca phe",
            "cho",
            "meo",
            "phuot xe may",
            "san may",
            "leo nui",
            "bien",
            "hoc nhom",
            "da bong",
            "cau long",
            "chay bo",
            "pickleball",
            "gym",
            "ielts",
            "toeic",
            "lop 12",
            "dai hoc",
            "toan",
            "hoa",
            "poodle",
            "corgi",
            "meo anh long ngan");
    for (var x : examples) {
      assertThat(DICT.canonical(x)).as(x).isPresent();
    }
  }
}

package dev.platform.findsvc.domain.dictionary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.findsvc.adapter.out.catalog.DictionaryJson;
import dev.platform.findsvc.domain.post.PurposeKind;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DictionaryTest {

  static final Dictionary DICT = DictionaryJson.load(JsonMapper.builder().build()).dictionary();

  @Test
  void longest_synonym_wins_and_abbreviations_resolve() {
    assertThat(DICT.canonical("can cuoc cong dan")).isEqualTo(Optional.of("doc.national_id"));
    assertThat(DICT.canonical("can cuoc")).isEqualTo(Optional.of("doc.national_id"));
    assertThat(DICT.canonical("cmnd")).isEqualTo(Optional.of("doc.national_id"));
    assertThat(DICT.canonical("bop")).isEqualTo(Optional.of("wallet"));
    assertThat(DICT.canonical("Bằng lái")).isEqualTo(Optional.of("doc.driver_license"));
    assertThat(DICT.canonical("xe so")).isEqualTo(Optional.of("vehicle.motorbike"));
    assertThat(DICT.canonical("khong co gi")).isEmpty();
  }

  @Test
  void canonical_finds_the_longest_phrase_inside_a_longer_text() {
    assertThat(DICT.canonical("toi mat the atm chieu qua")).isEqualTo(Optional.of("doc.bank_card"));
  }

  @Test
  void documents_are_flagged() {
    assertThat(DICT.isDocument("doc.passport")).isTrue();
    assertThat(DICT.isDocument("wallet")).isFalse();
    assertThat(DICT.isDocument("nonsense")).isFalse();
    assertThat(DICT.itemCategory("keys")).isPresent();
    assertThat(DICT.itemCategory("keys").orElseThrow().group()).isEqualTo("KEYS");
  }

  @Test
  void topics_know_their_kind_including_subtopics() {
    assertThat(DICT.kindOf("travel.trip")).isEqualTo(PurposeKind.TRAVEL);
    assertThat(DICT.kindOf("study.group")).isEqualTo(PurposeKind.STUDY);
    assertThat(DICT.kindOf("activity.football")).isEqualTo(PurposeKind.ACTIVITY);
    assertThat(DICT.kindOf("travel.motorbike_tour")).isEqualTo(PurposeKind.TRAVEL);
    assertThat(DICT.isTopic("study.ielts")).isTrue();
    assertThatThrownBy(() -> DICT.kindOf("nope")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void species_have_breeds() {
    assertThat(DICT.breedsOf("dog")).contains("dog.poodle", "dog.corgi");
    assertThat(DICT.breedsOf("cat")).isNotEmpty();
    assertThat(DICT.breedsOf("unknown")).isEmpty();
    assertThat(DICT.isSpecies("bird")).isTrue();
    assertThat(DICT.isSpecies("other")).isTrue();
  }

  @Test
  void version_is_stable_and_non_blank() {
    assertThat(DICT.version()).isNotBlank();
    assertThat(DictionaryJson.load(JsonMapper.builder().build()).dictionary().version())
        .isEqualTo(DICT.version());
  }
}

package dev.platform.findsvc.domain.post;

import static dev.platform.findsvc.domain.post.PostFixtures.TODAY;
import static dev.platform.findsvc.domain.post.PostFixtures.document;
import static dev.platform.findsvc.domain.post.PostFixtures.location;
import static dev.platform.findsvc.domain.post.PostFixtures.lostItem;
import static dev.platform.findsvc.domain.post.PostFixtures.pet;
import static dev.platform.findsvc.domain.post.PostFixtures.pin;
import static dev.platform.findsvc.domain.post.PostFixtures.purpose;
import static dev.platform.findsvc.domain.post.PostFixtures.roommate;
import static dev.platform.findsvc.domain.post.PostFixtures.roommateAttrs;
import static dev.platform.findsvc.domain.post.PostFixtures.study;
import static dev.platform.findsvc.domain.post.PostFixtures.withAttrs;
import static dev.platform.findsvc.domain.post.PostFixtures.withDates;
import static dev.platform.findsvc.domain.post.PostFixtures.withDescription;
import static dev.platform.findsvc.domain.post.PostFixtures.withDoc;
import static dev.platform.findsvc.domain.post.PostFixtures.withEventDate;
import static dev.platform.findsvc.domain.post.PostFixtures.withLocation;
import static dev.platform.findsvc.domain.post.PostFixtures.withSide;
import static dev.platform.findsvc.domain.post.PostFixtures.withTitle;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PostValidatorTest {

  private final PostValidator validator = PostFixtures.validator();

  @Test
  void valid_drafts_of_every_domain_pass() {
    for (var d : List.of(lostItem(), document(), pet(), purpose(), study(), roommate())) {
      validator.validate(d, TODAY);
    }
  }

  @Test
  void blank_titles_are_generated() {
    assertThat(validator.validate(lostItem(), TODAY).title()).isEqualTo("Mất ví ở Hà Nội");
    assertThat(validator.validate(withSide(lostItem(), Side.FOUND), TODAY).title())
        .isEqualTo("Nhặt được ví ở Hà Nội");
    assertThat(validator.validate(pet(), TODAY).title()).isEqualTo("Lạc chó ở Hà Nội");
    assertThat(validator.validate(purpose(), TODAY).title())
        .isEqualTo("Tìm bạn phượt xe máy ở Tuyên Quang");
    assertThat(validator.validate(roommate(), TODAY).title())
        .isEqualTo("Tìm phòng ở ghép ở Hà Nội");
    assertThat(validator.validate(withTitle(lostItem(), "  Rơi ví  "), TODAY).title())
        .isEqualTo("Rơi ví");
  }

  @Test
  void purpose_kind_comes_from_the_topic() {
    assertThat(validator.purposeKind(purpose())).isEqualTo(PurposeKind.TRAVEL);
    assertThat(validator.purposeKind(study())).isEqualTo(PurposeKind.STUDY);
    assertThat(validator.purposeKind(lostItem())).isNull();
  }

  @Test
  void all_errors_are_reported_together() {
    var bad = withDescription(withEventDate(lostItem(), null), "x".repeat(2001));

    var ex = catchThrowableOfType(PostRejected.class, () -> validator.validate(bad, TODAY));

    assertThat(ex.errors())
        .containsExactlyInAnyOrder(
            new PostRejected.Error("event_date", "required"),
            new PostRejected.Error("description", "too_long"));
    assertThat(ex.reason()).isIn("required", "too_long");
  }

  @Test
  void rejection_message_never_contains_the_document_number() {
    var bad = withSide(document(), Side.SEEK);

    var ex = catchThrowableOfType(PostRejected.class, () -> validator.validate(bad, TODAY));

    assertThat(ex.getMessage()).doesNotContain("092");
    assertThat(document().toString()).doesNotContain("092").doesNotContain("Nguyễn");
  }

  static Stream<Arguments> rejections() {
    var cases = new ArrayList<Arguments>();
    // common
    cases.add(
        Arguments.of(
            "no domain",
            new PostDraft(null, Side.LOST, null, null, null, null, null, null, null, null),
            "domain",
            "required"));
    cases.add(Arguments.of("no side", withSide(lostItem(), null), "side", "required"));
    cases.add(Arguments.of("seek lost item", withSide(lostItem(), Side.SEEK), "side", "invalid"));
    cases.add(Arguments.of("seek pet", withSide(pet(), Side.SEEK), "side", "invalid"));
    cases.add(Arguments.of("lost purpose", withSide(purpose(), Side.LOST), "side", "invalid"));
    cases.add(Arguments.of("found roommate", withSide(roommate(), Side.FOUND), "side", "invalid"));
    cases.add(
        Arguments.of("long title", withTitle(lostItem(), "t".repeat(121)), "title", "too_long"));
    cases.add(
        Arguments.of(
            "long description",
            withDescription(pet(), "d".repeat(2001)),
            "description",
            "too_long"));
    cases.add(
        Arguments.of(
            "no location", withLocation(pet(), null), "location.province_new", "required"));
    cases.add(
        Arguments.of(
            "no province",
            withLocation(lostItem(), location(null, null)),
            "location.province_new",
            "required"));
    cases.add(
        Arguments.of(
            "unknown province",
            withLocation(purpose(), location("atlantis", null)),
            "location.province_new",
            "unknown"));
    cases.add(
        Arguments.of(
            "old province not in new",
            withLocation(roommate(), location("ha-noi", "vinh-phuc")),
            "location.province_old",
            "mismatch"));
    cases.add(
        Arguments.of(
            "unknown old province",
            withLocation(roommate(), location("ha-noi", "atlantis")),
            "location.province_old",
            "unknown"));
    cases.add(
        Arguments.of(
            "long ward",
            withLocation(
                lostItem(), new Location("ha-noi", null, "w".repeat(81), List.of(), null, null)),
            "location.ward",
            "too_long"));
    cases.add(
        Arguments.of(
            "six landmarks",
            withLocation(
                lostItem(),
                new Location("ha-noi", null, null, Collections.nCopies(6, "chợ"), null, null)),
            "location.landmarks",
            "too_many"));
    cases.add(
        Arguments.of(
            "long landmark",
            withLocation(
                lostItem(),
                new Location("ha-noi", null, null, List.of("l".repeat(81)), null, null)),
            "location.landmarks",
            "too_long"));
    cases.add(
        Arguments.of(
            "lat outside vietnam",
            withLocation(lostItem(), pin(48.85, 105.0)),
            "location.lat",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "lng outside vietnam",
            withLocation(lostItem(), pin(21.0, 2.35)),
            "location.lng",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "lat without lng", withLocation(pet(), pin(21.0, null)), "location.lng", "required"));
    cases.add(Arguments.of("no attributes", withAttrs(lostItem(), null), "attributes", "required"));
    cases.add(
        Arguments.of(
            "pet attrs on lost item",
            withAttrs(lostItem(), pet().attributes()),
            "attributes",
            "wrong_domain"));
    // lost item
    cases.add(
        Arguments.of(
            "no category",
            withAttrs(lostItem(), new LostItemAttrs(null, null, null, null)),
            "attributes.category",
            "required"));
    cases.add(
        Arguments.of(
            "unknown category",
            withAttrs(lostItem(), new LostItemAttrs("spaceship", null, null, null)),
            "attributes.category",
            "unknown"));
    cases.add(
        Arguments.of(
            "long brand",
            withAttrs(lostItem(), new LostItemAttrs("wallet", null, null, "b".repeat(81))),
            "attributes.brand",
            "too_long"));
    cases.add(
        Arguments.of("no event date", withEventDate(lostItem(), null), "event_date", "required"));
    cases.add(
        Arguments.of(
            "future event date",
            withEventDate(lostItem(), TODAY.plusDays(1)),
            "event_date",
            "in_future"));
    cases.add(
        Arguments.of(
            "event older than a year",
            withEventDate(lostItem(), TODAY.minusYears(1).minusDays(1)),
            "event_date",
            "too_old"));
    cases.add(
        Arguments.of(
            "doc number on a wallet",
            withDoc(lostItem(), new DocSecret("001092001234", null)),
            "doc_number",
            "doc_number_not_allowed"));
    cases.add(
        Arguments.of(
            "doc number on a pet",
            withDoc(pet(), new DocSecret("001092001234", null)),
            "doc_number",
            "doc_number_not_allowed"));
    cases.add(
        Arguments.of(
            "holder name without number",
            withDoc(document(), new DocSecret(null, "Nguyễn Văn A")),
            "doc_number",
            "required"));
    cases.add(
        Arguments.of(
            "number without digits or letters",
            withDoc(document(), new DocSecret(" -.- ", null)),
            "doc_number",
            "invalid"));
    cases.add(
        Arguments.of(
            "number too long",
            withDoc(document(), new DocSecret("1".repeat(65), null)),
            "doc_number",
            "too_long"));
    // pet
    cases.add(
        Arguments.of(
            "no species",
            withAttrs(pet(), new PetAttrs(null, null, null, null, null, null)),
            "attributes.species",
            "required"));
    cases.add(
        Arguments.of(
            "unknown species",
            withAttrs(pet(), new PetAttrs("dragon", null, null, null, null, null)),
            "attributes.species",
            "unknown"));
    cases.add(
        Arguments.of(
            "breed of another species",
            withAttrs(pet(), new PetAttrs("cat", "dog.corgi", null, null, null, null)),
            "attributes.breed",
            "unknown_breed"));
    cases.add(
        Arguments.of(
            "free text breed",
            withAttrs(pet(), new PetAttrs("dog", "corgi lai", null, null, null, null)),
            "attributes.breed",
            "unknown_breed"));
    cases.add(Arguments.of("pet no date", withEventDate(pet(), null), "event_date", "required"));
    cases.add(
        Arguments.of(
            "pet future date", withEventDate(pet(), TODAY.plusDays(3)), "event_date", "in_future"));
    // purpose
    cases.add(
        Arguments.of(
            "no topic",
            withAttrs(purpose(), purposeAttrs(null, null)),
            "attributes.topic",
            "required"));
    cases.add(
        Arguments.of(
            "unknown topic",
            withAttrs(purpose(), purposeAttrs("travel.moon", null)),
            "attributes.topic",
            "unknown"));
    cases.add(
        Arguments.of(
            "subtopic of another kind",
            withAttrs(purpose(), purposeAttrs("study.group", "travel.hiking")),
            "attributes.subtopic",
            "mismatch"));
    cases.add(
        Arguments.of(
            "no date from",
            withDates(purpose(), null, TODAY.plusDays(3)),
            "date_from",
            "required"));
    cases.add(Arguments.of("no date to", withDates(purpose(), TODAY, null), "date_to", "required"));
    cases.add(
        Arguments.of(
            "date to before from",
            withDates(purpose(), TODAY.plusDays(5), TODAY.plusDays(4)),
            "date_to",
            "before_date_from"));
    cases.add(
        Arguments.of(
            "span over a year",
            withDates(purpose(), TODAY, TODAY.plusDays(366)),
            "date_to",
            "too_long"));
    cases.add(
        Arguments.of(
            "date to in the past",
            withDates(purpose(), TODAY.minusDays(5), TODAY.minusDays(1)),
            "date_to",
            "in_past"));
    cases.add(
        Arguments.of(
            "purpose budget order",
            withAttrs(
                purpose(),
                new PurposeAttrs(
                    "travel.trip", null, null, null, null, null, null, 5L, 4L, null, null, null)),
            "attributes.budget_max",
            "below_min"));
    cases.add(
        Arguments.of(
            "purpose age order",
            withAttrs(
                purpose(),
                new PurposeAttrs(
                    "travel.trip", null, null, null, 30, 20, null, null, null, null, null, null)),
            "attributes.age_max",
            "below_min"));
    cases.add(
        Arguments.of(
            "zero people",
            withAttrs(
                purpose(),
                new PurposeAttrs(
                    "travel.trip", null, 0, null, null, null, null, null, null, null, null, null)),
            "attributes.people_needed",
            "out_of_range"));
    // roommate
    cases.add(
        Arguments.of(
            "no area and no pin",
            withLocation(
                withAttrs(roommate(), roommateAttrs(List.of(), null, null, TODAY)),
                location("ha-noi", null)),
            "attributes.areas",
            "required"));
    cases.add(
        Arguments.of(
            "eleven areas",
            withAttrs(roommate(), roommateAttrs(Collections.nCopies(11, "a"), null, null, TODAY)),
            "attributes.areas",
            "too_many"));
    cases.add(
        Arguments.of(
            "pin without radius",
            withLocation(
                withAttrs(roommate(), roommateAttrs(List.of(), null, null, TODAY)),
                pin(21.0, 105.8)),
            "attributes.radius_km",
            "required"));
    cases.add(
        Arguments.of(
            "radius 21 km",
            withLocation(
                withAttrs(roommate(), roommateAttrs(List.of(), 21, null, TODAY)), pin(21.0, 105.8)),
            "attributes.radius_km",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "cleanliness 6",
            withAttrs(roommate(), roommateAttrs(List.of("Cầu Giấy"), null, 6, TODAY)),
            "attributes.cleanliness",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "cleanliness 0",
            withAttrs(roommate(), roommateAttrs(List.of("Cầu Giấy"), null, 0, TODAY)),
            "attributes.cleanliness",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "move in too early",
            withAttrs(roommate(), roommateAttrs(List.of("a"), null, null, TODAY.minusDays(31))),
            "attributes.move_in_date",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "move in too late",
            withAttrs(roommate(), roommateAttrs(List.of("a"), null, null, TODAY.plusDays(366))),
            "attributes.move_in_date",
            "out_of_range"));
    cases.add(
        Arguments.of(
            "no move in",
            withAttrs(roommate(), roommateAttrs(List.of("a"), null, null, null)),
            "attributes.move_in_date",
            "required"));
    cases.add(
        Arguments.of(
            "no want gender",
            withAttrs(
                roommate(),
                new RoommateAttrs(
                    List.of("a"),
                    null,
                    null,
                    1,
                    2,
                    TODAY,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null)),
            "attributes.want_gender",
            "required"));
    cases.add(
        Arguments.of(
            "no budget",
            withAttrs(
                roommate(),
                new RoommateAttrs(
                    List.of("a"),
                    null,
                    WantGender.ANY,
                    0,
                    0,
                    TODAY,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null)),
            "attributes.budget_max",
            "required"));
    cases.add(
        Arguments.of(
            "roommate budget order",
            withAttrs(
                roommate(),
                new RoommateAttrs(
                    List.of("a"),
                    null,
                    WantGender.ANY,
                    5,
                    4,
                    TODAY,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null)),
            "attributes.budget_max",
            "below_min"));
    cases.add(
        Arguments.of(
            "unknown hometown",
            withAttrs(
                roommate(),
                new RoommateAttrs(
                    List.of("a"),
                    null,
                    WantGender.ANY,
                    1,
                    2,
                    TODAY,
                    false,
                    null,
                    "atlantis",
                    null,
                    null,
                    null,
                    null)),
            "attributes.hometown_province",
            "unknown"));
    return cases.stream();
  }

  private static PurposeAttrs purposeAttrs(String topic, String subtopic) {
    return new PurposeAttrs(
        topic, subtopic, null, null, null, null, null, null, null, null, null, null);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("rejections")
  void rejects(String name, PostDraft draft, String field, String reason) {
    assertThatThrownBy(() -> validator.validate(draft, TODAY))
        .isInstanceOfSatisfying(
            PostRejected.class,
            ex -> assertThat(ex.errors()).contains(new PostRejected.Error(field, reason)));
  }

  @Test
  void boundaries_are_accepted() {
    validator.validate(withEventDate(lostItem(), TODAY), TODAY);
    validator.validate(withEventDate(pet(), TODAY.minusYears(1)), TODAY);
    validator.validate(withDates(purpose(), TODAY.minusDays(3), TODAY), TODAY);
    validator.validate(withDates(purpose(), TODAY, TODAY.plusDays(365)), TODAY);
    validator.validate(
        withAttrs(roommate(), roommateAttrs(List.of("a"), null, 1, TODAY.minusDays(30))), TODAY);
    validator.validate(
        withAttrs(roommate(), roommateAttrs(List.of("a"), null, 5, TODAY.plusDays(365))), TODAY);
    validator.validate(
        withLocation(
            withAttrs(roommate(), roommateAttrs(List.of(), 20, null, TODAY)), pin(8.0, 110.0)),
        TODAY);
    validator.validate(withLocation(roommate(), location("phu-tho", "vinh-phuc")), TODAY);
    validator.validate(withTitle(lostItem(), "t".repeat(120)), TODAY);
  }
}

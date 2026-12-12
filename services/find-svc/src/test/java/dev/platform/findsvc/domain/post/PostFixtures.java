package dev.platform.findsvc.domain.post;

import dev.platform.findsvc.adapter.out.catalog.DictionaryJson;
import dev.platform.findsvc.adapter.out.catalog.ProvinceCatalogJson;
import dev.platform.findsvc.domain.dictionary.Dictionary;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/** Valid drafts for each domain, built against a fixed "today", and copy helpers. */
public final class PostFixtures {

  public static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
  public static final Dictionary DICTIONARY = DictionaryJson.load(JsonMapper.shared()).dictionary();
  public static final ProvinceCatalog PROVINCES = ProvinceCatalogJson.load(JsonMapper.shared());

  private PostFixtures() {}

  public static PostValidator validator() {
    return new PostValidator(DICTIONARY, PROVINCES);
  }

  public static Location hanoi() {
    return new Location("ha-noi", null, "Phường Láng", List.of("đường Láng"), 21.0285, 105.8048);
  }

  public static PostDraft lostItem() {
    return new PostDraft(
        PostDomain.LOST_ITEM,
        Side.LOST,
        null,
        "Ví da đen, có ít tiền",
        hanoi(),
        TODAY.minusDays(1),
        null,
        null,
        new LostItemAttrs("wallet", "đen", "da", null),
        null);
  }

  public static PostDraft document() {
    return withDoc(
        withAttrs(lostItem(), new LostItemAttrs("doc.national_id", null, null, null)),
        new DocSecret("001 092-001.234", "Nguyễn Văn A"));
  }

  public static PostDraft pet() {
    return new PostDraft(
        PostDomain.PET,
        Side.LOST,
        null,
        "Chó corgi vàng, vòng cổ đỏ",
        hanoi(),
        TODAY.minusDays(2),
        null,
        null,
        new PetAttrs("dog", "dog.corgi", "vàng", "đuôi cụt", true, "Lu"),
        null);
  }

  public static PostDraft purpose() {
    return new PostDraft(
        PostDomain.PURPOSE,
        Side.SEEK,
        null,
        "Đi Hà Giang 3 ngày",
        new Location("tuyen-quang", "ha-giang", null, List.of(), null, null),
        null,
        TODAY.plusDays(10),
        TODAY.plusDays(12),
        new PurposeAttrs(
            "travel.trip",
            "travel.motorbike_tour",
            2,
            WantGender.ANY,
            18,
            30,
            null,
            1_000_000L,
            3_000_000L,
            "xe máy",
            null,
            null),
        null);
  }

  public static PostDraft study() {
    return withAttrs(
        purpose(),
        new PurposeAttrs(
            "study.group",
            "study.math",
            3,
            WantGender.ANY,
            null,
            null,
            "lớp 11",
            null,
            null,
            null,
            "toán",
            "11"));
  }

  public static PostDraft roommate() {
    return new PostDraft(
        PostDomain.ROOMMATE,
        Side.SEEK,
        null,
        "Tìm bạn nữ ở ghép gần ĐH Bách khoa",
        hanoi(),
        null,
        null,
        null,
        roommateAttrs(List.of("Cầu Giấy", "Đống Đa"), null, 4, TODAY.plusDays(10)),
        null);
  }

  public static RoommateAttrs roommateAttrs(
      List<String> areas, Integer radiusKm, Integer cleanliness, LocalDate moveIn) {
    return new RoommateAttrs(
        areas,
        radiusKm,
        WantGender.FEMALE,
        2_000_000,
        4_000_000,
        moveIn,
        false,
        "ĐH Bách khoa",
        "vinh-phuc",
        cleanliness,
        Schedule.EARLY,
        Tolerance.NO,
        Tolerance.NO);
  }

  public static PostDraft withSide(PostDraft d, Side side) {
    return new PostDraft(
        d.domain(),
        side,
        d.title(),
        d.description(),
        d.location(),
        d.eventDate(),
        d.dateFrom(),
        d.dateTo(),
        d.attributes(),
        d.doc());
  }

  public static PostDraft withTitle(PostDraft d, String title) {
    return new PostDraft(
        d.domain(),
        d.side(),
        title,
        d.description(),
        d.location(),
        d.eventDate(),
        d.dateFrom(),
        d.dateTo(),
        d.attributes(),
        d.doc());
  }

  public static PostDraft withDescription(PostDraft d, String description) {
    return new PostDraft(
        d.domain(),
        d.side(),
        d.title(),
        description,
        d.location(),
        d.eventDate(),
        d.dateFrom(),
        d.dateTo(),
        d.attributes(),
        d.doc());
  }

  public static PostDraft withLocation(PostDraft d, Location location) {
    return new PostDraft(
        d.domain(),
        d.side(),
        d.title(),
        d.description(),
        location,
        d.eventDate(),
        d.dateFrom(),
        d.dateTo(),
        d.attributes(),
        d.doc());
  }

  public static PostDraft withEventDate(PostDraft d, LocalDate eventDate) {
    return new PostDraft(
        d.domain(),
        d.side(),
        d.title(),
        d.description(),
        d.location(),
        eventDate,
        d.dateFrom(),
        d.dateTo(),
        d.attributes(),
        d.doc());
  }

  public static PostDraft withDates(PostDraft d, LocalDate from, LocalDate to) {
    return new PostDraft(
        d.domain(),
        d.side(),
        d.title(),
        d.description(),
        d.location(),
        d.eventDate(),
        from,
        to,
        d.attributes(),
        d.doc());
  }

  public static PostDraft withAttrs(PostDraft d, Attributes attributes) {
    return new PostDraft(
        d.domain(),
        d.side(),
        d.title(),
        d.description(),
        d.location(),
        d.eventDate(),
        d.dateFrom(),
        d.dateTo(),
        attributes,
        d.doc());
  }

  public static PostDraft withDoc(PostDraft d, DocSecret doc) {
    return new PostDraft(
        d.domain(),
        d.side(),
        d.title(),
        d.description(),
        d.location(),
        d.eventDate(),
        d.dateFrom(),
        d.dateTo(),
        d.attributes(),
        doc);
  }

  public static Location location(String provinceNew, String provinceOld) {
    return new Location(provinceNew, provinceOld, null, List.of(), null, null);
  }

  public static Location pin(Double lat, Double lng) {
    return new Location("ha-noi", null, null, List.of(), lat, lng);
  }
}

package dev.platform.findsvc.domain.post;

import dev.platform.findsvc.domain.dictionary.Dictionary;
import dev.platform.findsvc.domain.dictionary.Topic;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Checks a {@link PostDraft} against the rules of its domain (spec §5) and returns it cleaned:
 * strings trimmed, blank optional strings dropped, a generated title when none was given. Every
 * problem is collected into one {@link PostRejected}.
 */
public final class PostValidator {

  static final int TITLE_MAX = 120;
  static final int DESCRIPTION_MAX = 2000;
  static final int SHORT_TEXT_MAX = 80;
  static final int LANDMARKS_MAX = 5;
  static final int AREAS_MAX = 10;
  static final int DOC_NUMBER_MAX = 64;
  static final int HOLDER_NAME_MAX = 120;
  static final int SPAN_MAX_DAYS = 365;

  private static final String REQUIRED = "required";
  private static final String UNKNOWN = "unknown";
  private static final String TOO_LONG = "too_long";
  private static final String OUT_OF_RANGE = "out_of_range";
  private static final String BELOW_MIN = "below_min";

  private final Dictionary dictionary;
  private final ProvinceCatalog provinces;

  public PostValidator(Dictionary dictionary, ProvinceCatalog provinces) {
    this.dictionary = dictionary;
    this.provinces = provinces;
  }

  /** The purpose kind that {@code AgePolicy} needs: from the topic of a valid PURPOSE draft. */
  public PurposeKind purposeKind(PostDraft draft) {
    if (draft.attributes() instanceof PurposeAttrs p && dictionary.isTopic(p.topic())) {
      return dictionary.kindOf(p.topic());
    }
    return null;
  }

  /** The new province a new or old province code belongs to, if the code is known. */
  public Optional<String> newProvinceOf(String code) {
    if (provinces.byCode(code).isPresent()) {
      return Optional.of(code);
    }
    return provinces.oldByCode(code).map(o -> o.newCode());
  }

  public PostDraft validate(PostDraft draft, LocalDate today) {
    var errors = new Errors();
    if (draft.domain() == null) {
      errors.add("domain", REQUIRED);
      throw errors.rejection();
    }
    side(draft, errors);
    var title = trim(draft.title());
    if (title != null && title.length() > TITLE_MAX) {
      errors.add("title", TOO_LONG);
    }
    var description = trim(draft.description());
    if (description != null && description.length() > DESCRIPTION_MAX) {
      errors.add("description", TOO_LONG);
    }
    var location = location(draft.location(), errors);
    var attributes = draft.attributes();
    if (attributes == null) {
      errors.add("attributes", REQUIRED);
    } else if (attributes.domain() != draft.domain()) {
      errors.add("attributes", "wrong_domain");
      attributes = null;
    }
    var eventDate = draft.eventDate();
    var dateFrom = draft.dateFrom();
    var dateTo = draft.dateTo();
    switch (draft.domain()) {
      case LOST_ITEM -> {
        if (attributes instanceof LostItemAttrs a) {
          attributes = lostItem(a, errors);
        }
        eventDate(eventDate, today, errors);
        dateFrom = null;
        dateTo = null;
      }
      case PET -> {
        if (attributes instanceof PetAttrs a) {
          attributes = pet(a, errors);
        }
        eventDate(eventDate, today, errors);
        dateFrom = null;
        dateTo = null;
      }
      case PURPOSE -> {
        if (attributes instanceof PurposeAttrs a) {
          attributes = purpose(a, errors);
        }
        dateRange(dateFrom, dateTo, today, errors);
        eventDate = null;
      }
      case ROOMMATE -> {
        if (attributes instanceof RoommateAttrs a) {
          attributes = roommate(a, location, today, errors);
        }
        eventDate = null;
        dateFrom = null;
        dateTo = null;
      }
    }
    var doc = doc(draft, errors);
    errors.throwIfAny();
    if (title == null) {
      title = generatedTitle(draft.side(), attributes, location);
    }
    return new PostDraft(
        draft.domain(),
        draft.side(),
        title,
        description,
        location,
        eventDate,
        dateFrom,
        dateTo,
        attributes,
        doc);
  }

  private static void side(PostDraft draft, Errors errors) {
    if (draft.side() == null) {
      errors.add("side", REQUIRED);
      return;
    }
    var allowed =
        switch (draft.domain()) {
          case LOST_ITEM, PET -> Set.of(Side.LOST, Side.FOUND);
          case PURPOSE, ROOMMATE -> Set.of(Side.SEEK);
        };
    if (!allowed.contains(draft.side())) {
      errors.add("side", "invalid");
    }
  }

  private Location location(Location location, Errors errors) {
    if (location == null) {
      errors.add("location.province_new", REQUIRED);
      return null;
    }
    var provinceNew = trim(location.provinceNew());
    var provinceOld = trim(location.provinceOld());
    if (provinceNew == null) {
      errors.add("location.province_new", REQUIRED);
    } else if (provinces.byCode(provinceNew).isEmpty()) {
      errors.add("location.province_new", UNKNOWN);
    }
    if (provinceOld != null) {
      var old = provinces.oldByCode(provinceOld);
      if (old.isEmpty()) {
        errors.add("location.province_old", UNKNOWN);
      } else if (provinceNew != null && !old.get().newCode().equals(provinceNew)) {
        errors.add("location.province_old", "mismatch");
      }
    }
    var ward = trim(location.ward());
    if (ward != null && ward.length() > SHORT_TEXT_MAX) {
      errors.add("location.ward", TOO_LONG);
    }
    var landmarks = new ArrayList<String>();
    for (var l : location.landmarks()) {
      var t = trim(l);
      if (t != null) {
        landmarks.add(t);
      }
    }
    if (landmarks.size() > LANDMARKS_MAX) {
      errors.add("location.landmarks", "too_many");
    }
    if (landmarks.stream().anyMatch(l -> l.length() > SHORT_TEXT_MAX)) {
      errors.add("location.landmarks", TOO_LONG);
    }
    var lat = location.lat();
    var lng = location.lng();
    if (lat != null && lng == null) {
      errors.add("location.lng", REQUIRED);
    } else if (lng != null && lat == null) {
      errors.add("location.lat", REQUIRED);
    }
    if (lat != null && (lat.isNaN() || lat < 8 || lat > 24)) {
      errors.add("location.lat", OUT_OF_RANGE);
    }
    if (lng != null && (lng.isNaN() || lng < 102 || lng > 110)) {
      errors.add("location.lng", OUT_OF_RANGE);
    }
    return new Location(provinceNew, provinceOld, ward, landmarks, lat, lng);
  }

  private LostItemAttrs lostItem(LostItemAttrs a, Errors errors) {
    var category = trim(a.category());
    if (category == null) {
      errors.add("attributes.category", REQUIRED);
    } else if (dictionary.itemCategory(category).isEmpty()) {
      errors.add("attributes.category", UNKNOWN);
    }
    return new LostItemAttrs(
        category,
        shortText("attributes.color", a.color(), errors),
        shortText("attributes.material", a.material(), errors),
        shortText("attributes.brand", a.brand(), errors));
  }

  private PetAttrs pet(PetAttrs a, Errors errors) {
    var species = trim(a.species());
    var breed = trim(a.breed());
    if (species == null) {
      errors.add("attributes.species", REQUIRED);
    } else if (!dictionary.isSpecies(species)) {
      errors.add("attributes.species", UNKNOWN);
    } else if (breed != null && !dictionary.breedsOf(species).contains(breed)) {
      errors.add("attributes.breed", "unknown_breed");
    }
    return new PetAttrs(
        species,
        breed,
        shortText("attributes.color", a.color(), errors),
        shortText("attributes.marks", a.marks(), errors),
        a.collar(),
        shortText("attributes.pet_name", a.petName(), errors));
  }

  private PurposeAttrs purpose(PurposeAttrs a, Errors errors) {
    var topic = trim(a.topic());
    var subtopic = trim(a.subtopic());
    if (topic == null) {
      errors.add("attributes.topic", REQUIRED);
    } else if (!dictionary.isTopic(topic)) {
      errors.add("attributes.topic", UNKNOWN);
    } else if (subtopic != null) {
      if (!dictionary.isTopic(subtopic)) {
        errors.add("attributes.subtopic", UNKNOWN);
      } else if (dictionary.kindOf(subtopic) != dictionary.kindOf(topic)) {
        errors.add("attributes.subtopic", "mismatch");
      }
    }
    if (a.peopleNeeded() != null && (a.peopleNeeded() < 1 || a.peopleNeeded() > 50)) {
      errors.add("attributes.people_needed", OUT_OF_RANGE);
    }
    if (a.ageMin() != null && (a.ageMin() < 16 || a.ageMin() > 99)) {
      errors.add("attributes.age_min", OUT_OF_RANGE);
    }
    if (a.ageMax() != null && (a.ageMax() < 16 || a.ageMax() > 99)) {
      errors.add("attributes.age_max", OUT_OF_RANGE);
    }
    if (a.ageMin() != null && a.ageMax() != null && a.ageMax() < a.ageMin()) {
      errors.add("attributes.age_max", BELOW_MIN);
    }
    if (a.budgetMin() != null && a.budgetMin() < 0) {
      errors.add("attributes.budget_min", OUT_OF_RANGE);
    }
    if (a.budgetMax() != null && a.budgetMax() < 0) {
      errors.add("attributes.budget_max", OUT_OF_RANGE);
    }
    if (a.budgetMin() != null && a.budgetMax() != null && a.budgetMax() < a.budgetMin()) {
      errors.add("attributes.budget_max", BELOW_MIN);
    }
    return new PurposeAttrs(
        topic,
        subtopic,
        a.peopleNeeded(),
        a.wantGender(),
        a.ageMin(),
        a.ageMax(),
        shortText("attributes.level", a.level(), errors),
        a.budgetMin(),
        a.budgetMax(),
        shortText("attributes.transport", a.transport(), errors),
        shortText("attributes.subject", a.subject(), errors),
        shortText("attributes.grade", a.grade(), errors));
  }

  private RoommateAttrs roommate(
      RoommateAttrs a, Location location, LocalDate today, Errors errors) {
    var areas = new ArrayList<String>();
    for (var area : a.areas()) {
      var t = trim(area);
      if (t != null) {
        areas.add(t);
      }
    }
    if (areas.size() > AREAS_MAX) {
      errors.add("attributes.areas", "too_many");
    }
    if (areas.stream().anyMatch(s -> s.length() > SHORT_TEXT_MAX)) {
      errors.add("attributes.areas", TOO_LONG);
    }
    var pinned = location != null && location.hasPin();
    if (a.radiusKm() != null && (a.radiusKm() < 1 || a.radiusKm() > 20)) {
      errors.add("attributes.radius_km", OUT_OF_RANGE);
    }
    if (areas.isEmpty()) {
      if (!pinned) {
        errors.add("attributes.areas", REQUIRED);
      } else if (a.radiusKm() == null) {
        errors.add("attributes.radius_km", REQUIRED);
      }
    }
    if (a.wantGender() == null) {
      errors.add("attributes.want_gender", REQUIRED);
    }
    if (a.budgetMin() < 0) {
      errors.add("attributes.budget_min", OUT_OF_RANGE);
    }
    if (a.budgetMax() <= 0) {
      errors.add("attributes.budget_max", REQUIRED);
    } else if (a.budgetMax() < a.budgetMin()) {
      errors.add("attributes.budget_max", BELOW_MIN);
    }
    if (a.moveInDate() == null) {
      errors.add("attributes.move_in_date", REQUIRED);
    } else if (a.moveInDate().isBefore(today.minusDays(30))
        || a.moveInDate().isAfter(today.plusDays(365))) {
      errors.add("attributes.move_in_date", OUT_OF_RANGE);
    }
    if (a.cleanliness() != null && (a.cleanliness() < 1 || a.cleanliness() > 5)) {
      errors.add("attributes.cleanliness", OUT_OF_RANGE);
    }
    var hometown = trim(a.hometownProvince());
    if (hometown != null && newProvinceOf(hometown).isEmpty()) {
      errors.add("attributes.hometown_province", UNKNOWN);
    }
    var school = trim(a.school());
    if (school != null && school.length() > TITLE_MAX) {
      errors.add("attributes.school", TOO_LONG);
    }
    return new RoommateAttrs(
        areas,
        a.radiusKm(),
        a.wantGender(),
        a.budgetMin(),
        a.budgetMax(),
        a.moveInDate(),
        a.hasRoom(),
        school,
        hometown,
        a.cleanliness(),
        a.schedule(),
        a.smoking(),
        a.pets());
  }

  private static void eventDate(LocalDate date, LocalDate today, Errors errors) {
    if (date == null) {
      errors.add("event_date", REQUIRED);
    } else if (date.isAfter(today)) {
      errors.add("event_date", "in_future");
    } else if (date.isBefore(today.minusYears(1))) {
      errors.add("event_date", "too_old");
    }
  }

  private static void dateRange(LocalDate from, LocalDate to, LocalDate today, Errors errors) {
    if (from == null) {
      errors.add("date_from", REQUIRED);
    }
    if (to == null) {
      errors.add("date_to", REQUIRED);
      return;
    }
    if (to.isBefore(today)) {
      errors.add("date_to", "in_past");
    }
    if (from == null) {
      return;
    }
    if (to.isBefore(from)) {
      errors.add("date_to", "before_date_from");
    } else if (ChronoUnit.DAYS.between(from, to) > SPAN_MAX_DAYS) {
      errors.add("date_to", TOO_LONG);
    }
  }

  /** Document fields: only on a lost-item post whose category is a document. */
  private DocSecret doc(PostDraft draft, Errors errors) {
    var doc = draft.doc();
    if (doc == null || (trim(doc.number()) == null && trim(doc.holderName()) == null)) {
      return null;
    }
    var category = draft.attributes() instanceof LostItemAttrs a ? trim(a.category()) : null;
    if (draft.domain() != PostDomain.LOST_ITEM
        || category == null
        || !dictionary.isDocument(category)) {
      errors.add("doc_number", "doc_number_not_allowed");
      return null;
    }
    var number = doc.number();
    if (trim(number) == null) {
      errors.add("doc_number", REQUIRED);
    } else if (number.length() > DOC_NUMBER_MAX) {
      errors.add("doc_number", TOO_LONG);
    } else if (DocSecret.normalizeNumber(number).isEmpty()) {
      errors.add("doc_number", "invalid");
    }
    var holder = trim(doc.holderName());
    if (holder != null && holder.length() > HOLDER_NAME_MAX) {
      errors.add("doc_holder_name", TOO_LONG);
    }
    return new DocSecret(number, holder);
  }

  private static String shortText(String field, String value, Errors errors) {
    var t = trim(value);
    if (t != null && t.length() > SHORT_TEXT_MAX) {
      errors.add(field, TOO_LONG);
    }
    return t;
  }

  private static String trim(String s) {
    if (s == null) {
      return null;
    }
    var t = s.strip();
    return t.isEmpty() ? null : t;
  }

  // ---- generated titles ----

  private String generatedTitle(Side side, Attributes attributes, Location location) {
    var place = provinces.byCode(location.provinceNew()).map(p -> " ở " + p.name()).orElse("");
    var title =
        switch (attributes) {
          case LostItemAttrs a ->
              (side == Side.FOUND ? "Nhặt được " : "Mất ")
                  + shortLabel(dictionary.itemCategory(a.category()).orElseThrow().label());
          case PetAttrs a ->
              (side == Side.FOUND ? "Tìm thấy " : "Lạc ") + shortLabel(speciesLabel(a.species()));
          case PurposeAttrs a ->
              "Tìm bạn " + shortLabel(topicLabel(a.subtopic() != null ? a.subtopic() : a.topic()));
          case RoommateAttrs a -> a.hasRoom() ? "Tìm người ở ghép" : "Tìm phòng ở ghép";
        };
    var full = title + place;
    return full.length() > TITLE_MAX ? full.substring(0, TITLE_MAX).strip() : full;
  }

  private String speciesLabel(String code) {
    return dictionary.species().stream()
        .filter(s -> s.code().equals(code))
        .findFirst()
        .orElseThrow()
        .label();
  }

  private String topicLabel(String code) {
    return findTopic(dictionary.topics(), code).orElseThrow().label();
  }

  private static Optional<Topic> findTopic(List<Topic> topics, String code) {
    for (var t : topics) {
      if (t.code().equals(code)) {
        return Optional.of(t);
      }
      var sub = findTopic(t.subtopics(), code);
      if (sub.isPresent()) {
        return sub;
      }
    }
    return Optional.empty();
  }

  /** "Ví / bóp" -> "ví", "Phượt xe máy" -> "phượt xe máy"; acronyms such as "IELTS" are kept. */
  static String shortLabel(String label) {
    var first = label.split(" / ", 2)[0].strip();
    if (first.length() > 1 && Character.isLowerCase(first.charAt(1))) {
      return first.substring(0, 1).toLowerCase(Locale.ROOT) + first.substring(1);
    }
    return first;
  }

  private static final class Errors {
    private final List<PostRejected.Error> list = new ArrayList<>();

    void add(String field, String reason) {
      list.add(new PostRejected.Error(field, reason));
    }

    PostRejected rejection() {
      return new PostRejected(list);
    }

    void throwIfAny() {
      if (!list.isEmpty()) {
        throw rejection();
      }
    }
  }
}

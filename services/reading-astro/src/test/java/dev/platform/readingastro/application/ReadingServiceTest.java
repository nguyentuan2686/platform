package dev.platform.readingastro.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.readingastro.domain.AstroFacts.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReadingServiceTest {
  private static final Map<String, String> KNOWLEDGE =
      Map.of(
          "astro:frame=missing_knowledge", "Thiếu nội dung.",
          "astro:planet=Sun:sign=Aries", "Mặt Trời Bạch Dương.",
          "astro:aspect=Moon-square-Sun", "Góc vuông.",
          "astro:transit:aspect=Venus-trine-Moon", "Sao Kim.",
          "astro:transit:moon:phase=full", "Trăng tròn.");

  private final ReadingService service =
      new ReadingService(key -> Optional.ofNullable(KNOWLEDGE.get(key)));

  @Test
  void uncertain_moon_and_unknown_time_hide_dependent_interpretations() {
    var reading =
        service.basic(
            new Natal(
                false,
                true,
                "placidus",
                null,
                List.of(
                    new Body("Sun", "Aries", null),
                    new Body("Moon", "Gemini", null),
                    new Body("Pluto", "Aries", null)),
                null,
                null,
                List.of(new Aspect("Sun", "Moon", "square"))));

    assertThat(reading.sections())
        .extracting(ReadingService.Section::id)
        .containsExactly("opening", "sun", "planets", "aspects");
    assertThat(reading.notices())
        .extracting(ReadingService.Notice::code)
        .containsExactly("unknown-birth-time", "moon-sign-uncertain");
    assertThat(reading.sections())
        .extracting(ReadingService.Section::text)
        .contains("Mặt Trời Bạch Dương.")
        .doesNotContain("Góc vuông.");
  }

  @Test
  void natal_order_is_canonical_and_fallback_does_not_lose_available_text() {
    var reading =
        service.basic(
            new Natal(
                true,
                false,
                "whole-sign",
                "whole-sign",
                List.of(new Body("Sun", "Aries", 1), new Body("Moon", "Gemini", 3)),
                "Aries",
                "Capricorn",
                List.of(
                    new Aspect("Sun", "Moon", "square"),
                    new Aspect("Moon", "Sun", "square"),
                    new Aspect("Sun", "Jupiter", "trine"))));

    assertThat(reading.houseFallback()).isEqualTo("whole-sign");
    assertThat(reading.sections())
        .extracting(ReadingService.Section::id)
        .containsExactly("opening", "sun", "moon", "planets", "angles", "houses", "aspects");
    var aspects = reading.sections().getLast();
    assertThat(aspects.status()).isEqualTo("limited");
    assertThat(aspects.text()).isEqualTo("Góc vuông.\n\nThiếu nội dung.");
    assertThat(aspects.items())
        .containsExactly(
            new ReadingService.Item(
                "astro:aspect=Moon-square-Sun",
                "aspect",
                null,
                null,
                null,
                null,
                "Moon",
                "Sun",
                "square",
                "Góc vuông."));
  }

  @Test
  void items_carry_found_passages_with_their_subject_and_skip_missing_ones() {
    var knowledge =
        Map.of(
            "astro:frame=basic_opening", "Mở đầu.",
            "astro:frame=missing_knowledge", "Thiếu nội dung.",
            "astro:planet=Sun:sign=Aries", "Mặt Trời Bạch Dương.",
            "astro:planet=Venus:sign=Leo", "Kim Tinh Sư Tử.",
            "astro:planet=Sun:house=10", "Mặt Trời nhà 10.",
            "astro:angle=Asc:sign=Libra", "Mọc Thiên Bình.",
            "astro:aspect=Saturn-trine-Sun", "Tam hợp.");
    var reading =
        new ReadingService(key -> Optional.ofNullable(knowledge.get(key)))
            .basic(
                new Natal(
                    true,
                    false,
                    "placidus",
                    null,
                    List.of(
                        new Body("Sun", "Aries", 10),
                        new Body("Moon", "Gemini", 12),
                        new Body("Venus", "Leo", 11),
                        new Body("Mars", "Virgo", 12)),
                    "Libra",
                    "Cancer",
                    List.of(
                        new Aspect("Sun", "Saturn", "trine"),
                        new Aspect("Saturn", "Sun", "trine"),
                        new Aspect("Mars", "Moon", "square"))));
    var byId = new java.util.HashMap<String, ReadingService.Section>();
    reading.sections().forEach(section -> byId.put(section.id(), section));

    assertThat(byId.get("opening").items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.kind()).isEqualTo("frame");
              assertThat(item.text()).isEqualTo("Mở đầu.");
            });
    assertThat(byId.get("sun").status()).isEqualTo("available");
    assertThat(byId.get("sun").items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.key()).isEqualTo("astro:planet=Sun:sign=Aries");
              assertThat(item.kind()).isEqualTo("planet-sign");
              assertThat(item.body()).isEqualTo("Sun");
              assertThat(item.sign()).isEqualTo("Aries");
              assertThat(item.house()).isNull();
            });
    assertThat(byId.get("moon").items()).isEmpty();
    assertThat(byId.get("moon").text()).isEqualTo("Thiếu nội dung.");
    assertThat(byId.get("planets").status()).isEqualTo("limited");
    assertThat(byId.get("planets").text()).isEqualTo("Kim Tinh Sư Tử.\n\nThiếu nội dung.");
    assertThat(byId.get("planets").items())
        .extracting(ReadingService.Item::body, ReadingService.Item::text)
        .containsExactly(org.assertj.core.groups.Tuple.tuple("Venus", "Kim Tinh Sư Tử."));
    assertThat(byId.get("houses").items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.kind()).isEqualTo("planet-house");
              assertThat(item.body()).isEqualTo("Sun");
              assertThat(item.house()).isEqualTo(10);
              assertThat(item.sign()).isNull();
            });
    assertThat(byId.get("angles").items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.kind()).isEqualTo("angle-sign");
              assertThat(item.angle()).isEqualTo("Asc");
              assertThat(item.sign()).isEqualTo("Libra");
            });
    assertThat(byId.get("aspects").items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.key()).isEqualTo("astro:aspect=Saturn-trine-Sun");
              assertThat(item.a()).isEqualTo("Saturn");
              assertThat(item.b()).isEqualTo("Sun");
              assertThat(item.aspect()).isEqualTo("trine");
            });
  }

  @Test
  void daily_sections_carry_no_items() {
    var reading =
        service.today(
            LocalDate.of(2026, 12, 3),
            "UTC",
            new Transits(new Moon("Gemini", 12.5, 4, "natal", "full"), null, List.of()));

    assertThat(reading.sections()).allSatisfy(section -> assertThat(section.items()).isNull());
  }

  @Test
  void daily_preserves_transit_direction_and_uses_solar_notice_and_local_ingress() {
    var reading =
        service.today(
            LocalDate.of(2026, 12, 3),
            "Asia/Ho_Chi_Minh",
            new Transits(
                new Moon("Gemini", 12.5, 4, "solar", "full"),
                new Ingress("16:25", "Cancer"),
                List.of(new Aspect("Venus", "Moon", "trine"))));

    assertThat(reading.sections())
        .extracting(ReadingService.Section::id)
        .containsExactly(
            "opening", "moon-phase", "moon-sign", "moon-house", "moon-ingress", "transit-aspects");
    assertThat(reading.sections().get(4).text()).contains("16:25", "Cự Giải");
    assertThat(reading.sections().getLast().text()).isEqualTo("Sao Kim.");
    assertThat(reading.notices())
        .extracting(ReadingService.Notice::code)
        .containsExactly("solar-house");
  }

  @Test
  void excluded_points_never_reach_knowledge_lookup() {
    var keys = new ArrayList<String>();
    var tracked =
        new ReadingService(
            key -> {
              keys.add(key);
              return Optional.empty();
            });
    tracked.basic(
        new Natal(
            true,
            false,
            "placidus",
            null,
            List.of(
                new Body("Sun", "Aries", 1),
                new Body("Moon", "Gemini", 3),
                new Body("Pluto", "Aries", 1),
                new Body("Chiron", "Gemini", 3)),
            "Aries",
            "Capricorn",
            List.of(new Aspect("Pluto", "Sun", "square"), new Aspect("Chiron", "Moon", "trine"))));
    tracked.today(
        LocalDate.of(2026, 12, 3),
        "UTC",
        new Transits(
            new Moon("Gemini", 12.5, 4, "natal", "full"),
            null,
            List.of(
                new Aspect("Mars", "Pluto", "trine"), new Aspect("Venus", "Chiron", "square"))));

    assertThat(keys)
        .contains("astro:planet=Sun:sign=Aries")
        .noneMatch(key -> key.contains("Pluto") || key.contains("Chiron"));
  }
}

package dev.platform.readingastro.application;

import dev.platform.readingastro.domain.AstroFacts;
import dev.platform.readingastro.domain.AstroFacts.Aspect;
import dev.platform.readingastro.domain.AstroFacts.Body;
import dev.platform.readingastro.domain.AstroFacts.Ingress;
import dev.platform.readingastro.domain.AstroFacts.Moon;
import dev.platform.readingastro.domain.AstroFacts.Natal;
import dev.platform.readingastro.domain.AstroFacts.Transits;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ReadingService {
  private static final List<String> VI_SIGNS =
      List.of(
          "Bạch Dương",
          "Kim Ngưu",
          "Song Tử",
          "Cự Giải",
          "Sư Tử",
          "Xử Nữ",
          "Thiên Bình",
          "Bọ Cạp",
          "Nhân Mã",
          "Ma Kết",
          "Bảo Bình",
          "Song Ngư");

  @FunctionalInterface
  public interface Knowledge {
    Optional<String> find(String key);
  }

  /**
   * One reading section. {@code text} joins the passages (and, when one is missing, the
   * missing-knowledge line) as before; {@code items} lists only the passages found, each with its
   * structured subject so a client can give it a heading. Today's sections carry no items (null).
   */
  public record Section(String id, String status, String text, List<Item> items) {
    public Section(String id, String status, String text) {
      this(id, status, text, null);
    }
  }

  /**
   * A passage found in the knowledge base and what it is about. {@code kind} is one of {@code
   * frame}, {@code planet-sign}, {@code planet-house}, {@code angle-sign} or {@code aspect}; only
   * the subject fields of that kind are set (aspects: {@code a} and {@code b} in the key's
   * canonical order).
   */
  public record Item(
      String key,
      String kind,
      String body,
      String sign,
      Integer house,
      String angle,
      String a,
      String b,
      String aspect,
      String text) {
    static Item frame(String key) {
      return new Item(key, "frame", null, null, null, null, null, null, null, null);
    }

    static Item planetSign(Body body) {
      return new Item(
          "astro:planet=" + body.key() + ":sign=" + body.sign(),
          "planet-sign",
          body.key(),
          body.sign(),
          null,
          null,
          null,
          null,
          null,
          null);
    }

    static Item planetHouse(Body body) {
      return new Item(
          "astro:planet=" + body.key() + ":house=" + body.house(),
          "planet-house",
          body.key(),
          null,
          body.house(),
          null,
          null,
          null,
          null,
          null);
    }

    static Item angleSign(String angle, String sign) {
      return new Item(
          "astro:angle=" + angle + ":sign=" + sign,
          "angle-sign",
          null,
          sign,
          null,
          angle,
          null,
          null,
          null,
          null);
    }

    static Item aspect(Aspect aspect) {
      boolean ordered = aspect.a().compareTo(aspect.b()) < 0;
      String a = ordered ? aspect.a() : aspect.b();
      String b = ordered ? aspect.b() : aspect.a();
      return new Item(
          "astro:aspect=" + a + "-" + aspect.type() + "-" + b,
          "aspect",
          null,
          null,
          null,
          null,
          a,
          b,
          aspect.type(),
          null);
    }

    Item withText(String passage) {
      return new Item(key, kind, body, sign, house, angle, a, b, aspect, passage);
    }
  }

  public record Notice(String code, String text) {}

  public record BasicReading(
      String lang,
      boolean timeKnown,
      boolean moonSignUncertain,
      String houseSystem,
      String houseFallback,
      List<Section> sections,
      List<Notice> notices,
      String disclaimer) {}

  public record TodayReading(
      String lang,
      String date,
      String viewerZone,
      Moon moon,
      Ingress moonIngress,
      List<Section> sections,
      List<Notice> notices,
      String disclaimer) {}

  private final Knowledge knowledge;

  public ReadingService(Knowledge knowledge) {
    this.knowledge = knowledge;
  }

  public BasicReading basic(Natal chart) {
    var sections = new ArrayList<Section>();
    var notices = new ArrayList<Notice>();
    var bodies =
        chart.bodies().stream()
            .filter(body -> AstroFacts.PLANETS.contains(body.key()))
            .filter(body -> !chart.moonSignUncertain() || !body.key().equals("Moon"))
            .sorted(Comparator.comparingInt(body -> AstroFacts.PLANETS.indexOf(body.key())))
            .toList();
    sections.add(natal("opening", List.of(Item.frame(frameKey("basic_opening")))));
    sections.add(natal("sun", signItems(bodies.stream().filter(body -> body.key().equals("Sun")))));
    if (chart.moonSignUncertain()) {
      notices.add(
          notice("moon-sign-uncertain", "Vị trí cung của Mặt Trăng chưa xác định chắc chắn."));
    } else {
      sections.add(
          natal("moon", signItems(bodies.stream().filter(body -> body.key().equals("Moon")))));
    }
    sections.add(
        natal(
            "planets",
            signItems(
                bodies.stream()
                    .filter(body -> !body.key().equals("Sun") && !body.key().equals("Moon")))));
    if (chart.timeKnown()) {
      sections.add(
          natal(
              "angles",
              List.of(Item.angleSign("Asc", chart.asc()), Item.angleSign("MC", chart.mc()))));
      sections.add(
          natal(
              "houses",
              bodies.stream()
                  .filter(body -> body.house() != null)
                  .map(Item::planetHouse)
                  .toList()));
    } else {
      notices.addFirst(
          notice("unknown-birth-time", "Thiếu giờ sinh nên bỏ qua phần cung Mọc và các nhà."));
    }
    var aspects =
        chart.aspects().stream()
            .filter(aspect -> natalPoint(aspect.a(), chart) && natalPoint(aspect.b(), chart))
            .filter(aspect -> !aspect.a().equals(aspect.b()))
            .map(Item::aspect)
            .collect(
                Collectors.toMap(Item::key, item -> item, (first, second) -> first, TreeMap::new))
            .values()
            .stream()
            .toList();
    sections.add(natal("aspects", aspects));
    return new BasicReading(
        "vi",
        chart.timeKnown(),
        chart.moonSignUncertain(),
        chart.houseSystem(),
        chart.houseFallback(),
        List.copyOf(sections),
        List.copyOf(notices),
        disclaimer());
  }

  public TodayReading today(LocalDate date, String viewerZone, Transits facts) {
    var sections = new ArrayList<Section>();
    var moon = facts.moon();
    sections.add(section("opening", frameKey("today_opening")));
    sections.add(section("moon-phase", "astro:transit:moon:phase=" + moon.phase()));
    sections.add(section("moon-sign", "astro:transit:moon:sign=" + moon.sign()));
    sections.add(section("moon-house", "astro:transit:moon:house=" + moon.house()));
    if (facts.ingress() != null) {
      var ingress = facts.ingress();
      String sign = VI_SIGNS.get(AstroFacts.SIGNS.indexOf(ingress.sign()));
      sections.add(
          new Section(
              "moon-ingress",
              "available",
              "Mặt Trăng đi vào cung " + sign + " lúc " + ingress.at() + " theo giờ địa phương."));
    }
    var keys =
        facts.aspects().stream()
            .filter(aspect -> AstroFacts.PLANETS.subList(0, 5).contains(aspect.a()))
            .filter(
                aspect ->
                    AstroFacts.PLANETS.contains(aspect.b())
                        || (moon.houseBasis().equals("natal") && isAngle(aspect.b())))
            .map(
                aspect ->
                    "astro:transit:aspect=" + aspect.a() + "-" + aspect.type() + "-" + aspect.b())
            .distinct()
            .sorted()
            .toList();
    sections.add(section("transit-aspects", keys));
    var notices =
        moon.houseBasis().equals("solar")
            ? List.of(notice("solar-house", "Nhà của Mặt Trăng được tính từ cung Mặt Trời natal."))
            : List.<Notice>of();
    return new TodayReading(
        "vi",
        date.toString(),
        viewerZone,
        moon,
        facts.ingress(),
        List.copyOf(sections),
        notices,
        disclaimer());
  }

  private static boolean natalPoint(String point, Natal chart) {
    return (AstroFacts.PLANETS.contains(point) || (chart.timeKnown() && isAngle(point)))
        && (!chart.moonSignUncertain() || !point.equals("Moon"));
  }

  private static boolean isAngle(String point) {
    return point.equals("Asc") || point.equals("MC");
  }

  private static List<Item> signItems(Stream<Body> bodies) {
    return bodies.map(Item::planetSign).toList();
  }

  private Section natal(String id, List<Item> subjects) {
    var found =
        subjects.stream()
            .flatMap(item -> knowledge.find(item.key()).map(item::withText).stream())
            .toList();
    var section = compose(id, found.stream().map(Item::text).toList(), subjects.size());
    return new Section(section.id(), section.status(), section.text(), found);
  }

  private Section section(String id, String... keys) {
    return section(id, List.of(keys));
  }

  private Section section(String id, List<String> keys) {
    var snippets = keys.stream().map(knowledge::find).flatMap(Optional::stream).toList();
    return compose(id, snippets, keys.size());
  }

  private Section compose(String id, List<String> snippets, int expected) {
    if (expected > 0 && snippets.size() == expected) {
      return new Section(id, "available", String.join("\n\n", snippets));
    }
    String fallback = frame("missing_knowledge", "Phần này hiện chưa có lời luận đã duyệt.");
    var paragraphs = new ArrayList<>(snippets);
    paragraphs.add(fallback);
    return new Section(id, "limited", String.join("\n\n", paragraphs));
  }

  private Notice notice(String code, String fallback) {
    return new Notice(code, frame(code.replace('-', '_'), fallback));
  }

  private String disclaimer() {
    return frame("disclaimer", "Nội dung chiêm tinh dùng để tham khảo và tự suy ngẫm.");
  }

  private String frame(String name, String fallback) {
    return knowledge.find(frameKey(name)).orElse(fallback);
  }

  private static String frameKey(String name) {
    return "astro:frame=" + name;
  }
}

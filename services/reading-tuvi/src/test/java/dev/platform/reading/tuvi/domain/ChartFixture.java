package dev.platform.reading.tuvi.domain;

import dev.platform.reading.tuvi.domain.FlowLayer.Mutagen;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Test helper: builds domain records from the chart-svc-shaped JSON fixture (tests only). */
public final class ChartFixture {

  private ChartFixture() {}

  public static Chart load() {
    return load("/chart-fixture.json");
  }

  /** A chart-svc chart response stored as a test resource. */
  public static Chart load(String resource) {
    try (InputStream in = ChartFixture.class.getResourceAsStream(resource)) {
      JsonNode root = JsonMapper.builder().build().readTree(in);
      List<Palace> palaces = new ArrayList<>();
      for (JsonNode p : root.get("palaces")) {
        palaces.add(
            new Palace(
                p.get("key").asString(),
                p.get("nameVi").asString(),
                p.get("branch").asString(),
                p.get("isBody").asBoolean(),
                decade(p.get("decade")),
                stars(p.get("major")),
                stars(p.get("minor")),
                p.get("tuan").asBoolean(),
                p.get("triet").asBoolean(),
                adjective(p.get("adjective"))));
      }
      return new Chart(
          root.get("cuc").get("nameVi").asString(),
          root.get("thanPalace").asString(),
          strings(root.get("tuan")),
          strings(root.get("triet")),
          palaces,
          root.get("lunar").get("year").asInt());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  /** A chart-svc yearly layer stored as a test resource ({@code stars} optional). */
  public static FlowLayer yearly(String resource) {
    try (InputStream in = ChartFixture.class.getResourceAsStream(resource)) {
      JsonNode n = JsonMapper.builder().build().readTree(in);
      List<Mutagen> mutagens = new ArrayList<>();
      for (JsonNode m : n.get("mutagens")) {
        mutagens.add(new Mutagen(m.get("star").asString(), m.get("mutagen").asString()));
      }
      List<FlowLayer.FlowStar> stars = new ArrayList<>();
      if (n.has("stars")) {
        for (JsonNode s : n.get("stars")) {
          stars.add(
              new FlowLayer.FlowStar(s.get("star").asString(), s.get("palaceKey").asString()));
        }
      }
      return new FlowLayer(
          n.get("palaceKey").asString(),
          n.get("branch").asString(),
          n.get("stem").asString(),
          mutagens,
          stars);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  public static FlowLayer layer(String palaceKey, Mutagen... mutagens) {
    return new FlowLayer(palaceKey, "Zi", "Jia", List.of(mutagens));
  }

  private static Palace.Decade decade(JsonNode n) {
    return new Palace.Decade(n.get("from").asInt(), n.get("to").asInt());
  }

  /** Adjective stars carry a key and a name only; absent in older charts. */
  private static List<StarPlacement> adjective(JsonNode arr) {
    List<StarPlacement> out = new ArrayList<>();
    if (arr == null || !arr.isArray()) {
      return out;
    }
    for (JsonNode s : arr) {
      out.add(new StarPlacement(s.get("key").asString(), s.get("nameVi").asString(), null, null));
    }
    return out;
  }

  private static List<StarPlacement> stars(JsonNode arr) {
    List<StarPlacement> out = new ArrayList<>();
    for (JsonNode s : arr) {
      out.add(
          new StarPlacement(
              s.get("key").asString(),
              s.get("nameVi").asString(),
              s.get("brightness").isNull() ? null : s.get("brightness").asString(),
              s.get("mutagen").isNull() ? null : s.get("mutagen").asString()));
    }
    return out;
  }

  private static List<String> strings(JsonNode arr) {
    List<String> out = new ArrayList<>();
    arr.forEach(n -> out.add(n.asString()));
    return out;
  }
}

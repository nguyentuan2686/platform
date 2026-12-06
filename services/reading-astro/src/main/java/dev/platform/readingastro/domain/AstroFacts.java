package dev.platform.readingastro.domain;

import java.util.List;

public final class AstroFacts {
  public static final List<String> PLANETS =
      List.of(
          "Sun",
          "Moon",
          "Mercury",
          "Venus",
          "Mars",
          "Jupiter",
          "Saturn",
          "Uranus",
          "Neptune",
          "NorthNode");
  public static final List<String> SIGNS =
      List.of(
          "Aries",
          "Taurus",
          "Gemini",
          "Cancer",
          "Leo",
          "Virgo",
          "Libra",
          "Scorpio",
          "Sagittarius",
          "Capricorn",
          "Aquarius",
          "Pisces");
  public static final List<String> PHASES =
      List.of(
          "new",
          "waxing-crescent",
          "first-quarter",
          "waxing-gibbous",
          "full",
          "waning-gibbous",
          "last-quarter",
          "waning-crescent");
  public static final List<String> ASPECTS =
      List.of("conjunction", "opposition", "trine", "square", "sextile");

  private AstroFacts() {}

  public record Body(String key, String sign, Integer house) {}

  public record Aspect(String a, String b, String type) {}

  public record Natal(
      boolean timeKnown,
      boolean moonSignUncertain,
      String houseSystem,
      String houseFallback,
      List<Body> bodies,
      String asc,
      String mc,
      List<Aspect> aspects) {}

  public record Moon(String sign, double deg, int house, String houseBasis, String phase) {}

  public record Ingress(String at, String sign) {}

  public record Transits(Moon moon, Ingress ingress, List<Aspect> aspects) {}
}

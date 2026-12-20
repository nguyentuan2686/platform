package dev.platform.reading.tuvi.domain.qa;

import java.util.Map;

/**
 * The relative a question is read for, as the prompt names them: {@code relation} (wire code shared
 * with identity-svc), {@code label} (the name the caller gave, at most 40 characters), {@code
 * gender} ({@code male} or {@code female}) and {@code lunarAge} (tuổi âm this year). Never the
 * birth data. {@code toString} is redacted (the label is a name).
 */
public record AskedPerson(String relation, String label, String gender, int lunarAge) {

  private static final Map<String, String> RELATIONS_VI =
      Map.ofEntries(
          Map.entry("con_trai", "con trai"),
          Map.entry("con_gai", "con gái"),
          Map.entry("vo", "vợ"),
          Map.entry("chong", "chồng"),
          Map.entry("bo", "bố"),
          Map.entry("me", "mẹ"),
          Map.entry("anh", "anh trai"),
          Map.entry("chi", "chị gái"),
          Map.entry("em_trai", "em trai"),
          Map.entry("em_gai", "em gái"),
          Map.entry("chau", "cháu"),
          Map.entry("khac", "người thân"));

  /** The relation in Vietnamese ("con trai"); "người thân" for {@code khac}, null or unknown. */
  public static String relationVi(String code) {
    return code == null ? "người thân" : RELATIONS_VI.getOrDefault(code, "người thân");
  }

  /** "nam" or "nữ"; empty when unknown. */
  public String genderVi() {
    return "male".equals(gender) ? "nam" : "female".equals(gender) ? "nữ" : "";
  }

  @Override
  public String toString() {
    return "AskedPerson[relation=" + relation + "]";
  }
}

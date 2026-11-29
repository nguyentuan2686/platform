package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.List;

/**
 * The flow data of one calendar year, from chart-svc's yearly layer: {@code label} is {@code Năm
 * 2026 (năm nay)}, {@code Năm 2027 (năm sau)}, {@code Năm 2028} (or {@code Năm nay} when the year
 * is unknown); {@code flowPalaceVi} the lưu niên palace; {@code tuHoa} the year's Tứ Hóa ({@code
 * Thái Dương Hóa Kỵ, ...}, empty when none); {@code decade} the đại hạn in effect that year (empty
 * when unknown); {@code hits} the year's Tứ Hóa (and the lưu niên palace) that land on a palace of
 * the asked topic, each with the knowledge key that explains it.
 */
public record YearFact(
    int year,
    String label,
    String flowPalaceVi,
    String tuHoa,
    String decade,
    List<Hit> hits,
    YearlyVerdict.Verdict verdict,
    String outcomeVi,
    List<String> reasonsVi) {

  public YearFact {
    hits = List.copyOf(hits);
    reasonsVi = reasonsVi == null ? List.of() : List.copyOf(reasonsVi);
  }

  /** Without a verdict (the year is not asked, or unknown). */
  public YearFact(
      int year, String label, String flowPalaceVi, String tuHoa, String decade, List<Hit> hits) {
    this(year, label, flowPalaceVi, tuHoa, decade, hits, null, "", List.of());
  }

  /**
   * With {@code verdict} worded by default: the outcome is the topic and the level word ({@code
   * tình duyên của con: thuận}), each reason its chart fact. {@link #withWording} replaces them
   * with the approved texts.
   */
  public YearFact withVerdict(YearlyVerdict.Verdict v, QaTopic topic) {
    return new YearFact(
        year,
        label,
        flowPalaceVi,
        tuHoa,
        decade,
        hits,
        v,
        topic.labelVi() + " của con: " + v.level().wordVi(),
        v.reasons().stream().map(YearlyVerdict.Reason::factVi).toList());
  }

  /** The same verdict in the knowledge base's words. */
  public YearFact withWording(String outcome, List<String> reasons) {
    return new YearFact(year, label, flowPalaceVi, tuHoa, decade, hits, verdict, outcome, reasons);
  }

  /**
   * {@code KẾT LUẬN NĂM 2026: thuận – <outcome> (điểm 7/10; lý do: ...)}, the line the model words
   * (the 0–10 score for strength only; no "lý do" when no fact scored); empty without a verdict.
   */
  public String verdictLine() {
    if (verdict == null) {
      return "";
    }
    return "KẾT LUẬN NĂM "
        + year
        + ": "
        + verdict.level().wordVi()
        + " – "
        + outcomeVi
        + " (điểm "
        + dev.platform.reading.tuvi.domain.verdict.Score10.of(verdict.score())
        + "/10"
        + (named().isEmpty() ? "" : "; lý do: " + String.join("; ", named()))
        + ")";
  }

  /** The worded reasons, without the {@code none} one (nothing scored is no reason to give). */
  public List<String> named() {
    List<String> out = new java.util.ArrayList<>();
    for (int i = 0; i < reasonsVi.size(); i++) {
      if (verdict == null
          || i >= verdict.reasons().size()
          || !"none".equals(verdict.reasons().get(i).code())) {
        out.add(reasonsVi.get(i));
      }
    }
    return out;
  }

  /**
   * {@code mutagenVi} is {@code Lộc}, {@code Quyền}, {@code Khoa} or {@code Kỵ}, {@code starVi} the
   * star that carries it; for the lưu niên palace itself both are empty and {@code key} is null.
   */
  public record Hit(String palaceVi, String mutagenVi, String starVi, KnowledgeKey key) {

    /** {@code Thái Dương Hóa Kỵ vào cung Phu Thê} or {@code lưu niên vào đúng cung Phu Thê}. */
    public String text() {
      return mutagenVi.isEmpty()
          ? "lưu niên vào đúng cung " + palaceVi
          : starVi + " Hóa " + mutagenVi + " vào cung " + palaceVi;
    }
  }

  /** {@code lưu niên ở cung X[; Tứ Hóa năm: ...]}. */
  public String flow() {
    String text = "lưu niên ở cung " + flowPalaceVi;
    return tuHoa.isEmpty() ? text : text + "; Tứ Hóa năm: " + tuHoa;
  }

  /** {@code Thái Dương Hóa Kỵ vào cung Phu Thê, lưu niên vào đúng cung Phu Thê}, or empty. */
  public String hitsText() {
    return String.join(", ", hits.stream().map(Hit::text).toList());
  }

  /**
   * The {@code THỜI VẬN} line: {@code Năm 2026 (năm nay): lưu niên ở cung X; Tứ Hóa năm: ...; đại
   * hạn ở cung Y (2020–2029); với chuyện <topic>: ...}.
   */
  public String line(String topicVi) {
    StringBuilder sb = new StringBuilder(label).append(": ").append(flow());
    if (!decade.isEmpty()) {
      sb.append("; ").append(decade);
    }
    sb.append("; với chuyện ").append(topicVi).append(": ");
    sb.append(hits.isEmpty() ? "Tứ Hóa năm không vào cung nào của chủ đề" : hitsText());
    return sb.toString();
  }
}

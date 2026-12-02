package dev.platform.reading.tuvi.domain.verdict;

import java.util.Optional;

/**
 * The weight of a hạn a life stage may meet, from its {@link Score10} score: bình or better (4–10)
 * has none; trắc trở is nhẹ at 3 (raw −2) and trung bình at 2 (raw −3); nhiều trắc trở (0–1, raw −4
 * and below) is khá nặng ("hạn nặng" alone is a fear phrase, {@code SafetyLexicon.FEAR}). Said only
 * as a possibility ("có thể gặp hạn …").
 */
public enum Han {
  NHE("nhẹ"),
  TRUNG_BINH("trung bình"),
  NANG("khá nặng");

  private final String weightVi;

  Han(String weightVi) {
    this.weightVi = weightVi;
  }

  public static Optional<Han> of(int score10) {
    if (score10 >= 4) {
      return Optional.empty();
    }
    if (score10 == 3) {
      return Optional.of(NHE);
    }
    return Optional.of(score10 == 2 ? TRUNG_BINH : NANG);
  }

  /** {@code hạn nhẹ}, ...: what a wording of the stage must keep. */
  public String mustSayVi() {
    return "hạn " + weightVi;
  }

  /** {@code có thể gặp hạn nhẹ}, ...: how the template says it. */
  public String phraseVi() {
    return "có thể gặp " + mustSayVi();
  }
}

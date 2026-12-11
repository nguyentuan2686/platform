package dev.platform.findsvc.domain.text;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Folds Vietnamese text to lowercase ASCII words so accent and case never affect matching. */
public final class VietnameseText {

  private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

  private VietnameseText() {}

  /** "Vĩnh Phúc" and "VINH PHUC" both become "vinh phuc"; null is empty. */
  public static String normalize(String raw) {
    if (raw == null) {
      return "";
    }
    var nfd =
        Normalizer.normalize(Normalizer.normalize(raw, Normalizer.Form.NFC), Normalizer.Form.NFD);
    var folded = COMBINING_MARKS.matcher(nfd).replaceAll("").replace('đ', 'd').replace('Đ', 'D');
    return NON_ALNUM.matcher(folded.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
  }

  public static List<String> tokens(String raw) {
    var normalized = normalize(raw);
    return normalized.isEmpty() ? List.of() : Arrays.asList(normalized.split(" "));
  }
}

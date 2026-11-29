package dev.platform.reading.tuvi.domain.verdict;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Never the same sentence twice: a sentence already said (case, spacing and the final stop aside)
 * is dropped where it comes again, and a paragraph or line left empty goes with it. Fragments
 * shorter than {@value #MIN_KEY} letters ("Năm 2026.") are left alone.
 */
public final class SentenceDedup {

  static final int MIN_KEY = 12;

  /** A sentence ends at . ! ? or … followed by white space. */
  private static final Pattern BOUNDARY = Pattern.compile("(?<=[.!?…])\s+");

  private static final Pattern SPACES = Pattern.compile("\s+");

  private SentenceDedup() {}

  /** {@code text} with repeated sentences removed; paragraphs stay apart by a blank line. */
  public static String text(String text) {
    Set<String> seen = new HashSet<>();
    List<String> paragraphs = new ArrayList<>();
    for (String paragraph : text.split("\n\n", -1)) {
      List<String> lines = new ArrayList<>();
      for (String line : paragraph.split("\n", -1)) {
        String kept = line(line, seen);
        if (!kept.isEmpty() || line.isBlank()) {
          lines.add(kept);
        }
      }
      String joined = String.join("\n", lines);
      if (!joined.isBlank() || paragraph.isBlank()) {
        paragraphs.add(joined);
      }
    }
    return String.join("\n\n", paragraphs);
  }

  /** Each line with sentences already said (here or before, in {@code seen}) removed. */
  public static List<String> lines(List<String> lines, Set<String> seen) {
    List<String> out = new ArrayList<>();
    for (String l : lines) {
      String kept = line(l, seen);
      if (!kept.isEmpty()) {
        out.add(kept);
      }
    }
    return out;
  }

  private static String line(String line, Set<String> seen) {
    if (line.isBlank()) {
      return line;
    }
    List<String> kept = new ArrayList<>();
    String[] sentences = BOUNDARY.split(line.strip());
    for (String sentence : sentences) {
      String key = key(sentence);
      if (key.length() < MIN_KEY || seen.add(key)) {
        kept.add(sentence);
      }
    }
    // nothing dropped: the line exactly as it was
    return kept.size() == sentences.length ? line : String.join(" ", kept);
  }

  static String key(String sentence) {
    String s = Normalizer.normalize(sentence, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    s = SPACES.matcher(s).replaceAll(" ").strip();
    return s.replaceAll("[.!?…]+$", "");
  }
}

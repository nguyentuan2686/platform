package dev.platform.reading.tuvi.domain.qa;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A follow-up answer must not say again what an earlier answer of the thread said: a repeat wastes
 * a paid or limited question (local test 2026-12-08). A sentence of at least {@link #MIN_WORDS}
 * words is a repeat when at least {@link #THRESHOLD} of its word pairs (bigrams) appear in the
 * earlier answers of the thread (eval 2026-12-08: new sentences stayed under 0.45, paraphrased
 * repeats reached 0.5 to 0.7). Sentences naming different years are never compared: the same
 * verdict wording for another year is new content. Advice sentences count like any other.
 */
public final class ThreadRepeat {

  /** Share of a sentence's word pairs found in the earlier answers that makes it a repeat. */
  static final double THRESHOLD = 0.5;

  /** Shorter sentences ("Con cứ thong thả nhé.") are set phrases, not content. */
  static final int MIN_WORDS = 10;

  private static final Pattern SENTENCE = Pattern.compile("[^.!?\\n]+");
  private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
  private static final Pattern NUMBER = Pattern.compile("\\p{N}+");
  private static final String HISTORY = "HỘI THOẠI TRƯỚC";
  private static final String QUESTION = "CÂU HỎI:\n<<<";
  private static final String ANSWER = "- Ta đáp: ";

  private ThreadRepeat() {}

  /** The first sentence of {@code answer} that repeats one of {@code earlier}, if any. */
  public static Optional<String> repeated(String answer, List<String> earlier) {
    List<Sentence> before = before(earlier);
    for (Sentence s : sentences(answer)) {
      if (repeats(s, before)) {
        return Optional.of(s.text());
      }
    }
    return Optional.empty();
  }

  /** A sentence with its end punctuation and the spaces after it. */
  private static final Pattern SPAN = Pattern.compile("[^.!?\\n]+[.!?]*\\s*");

  /**
   * {@code answer} without its repeated sentences (each kept sentence as written, end punctuation
   * included); the answer itself when none repeats.
   */
  public static String withoutRepeats(String answer, List<String> earlier) {
    List<Sentence> before = before(earlier);
    StringBuilder out = new StringBuilder();
    Matcher m = SPAN.matcher(answer);
    while (m.find()) {
      List<Sentence> one = sentences(m.group());
      if (one.size() == 1 && repeats(one.getFirst(), before)) {
        continue;
      }
      out.append(m.group());
    }
    return out.toString().strip();
  }

  private static List<Sentence> before(List<String> earlier) {
    List<Sentence> before = new ArrayList<>();
    for (String text : earlier) {
      before.addAll(sentences(text));
    }
    return before;
  }

  private static boolean repeats(Sentence s, List<Sentence> before) {
    if (s.words().size() < MIN_WORDS) {
      return false;
    }
    // the word pairs of every earlier sentence it may be compared with, as one set: a sentence
    // that merges two earlier ones in new words is a repeat too
    Set<String> said = new HashSet<>();
    for (Sentence b : before) {
      if (s.numbers().equals(b.numbers()) || s.numbers().isEmpty() || b.numbers().isEmpty()) {
        said.addAll(b.pairs());
      }
    }
    return overlap(s.pairs(), said) >= THRESHOLD;
  }

  /** The earlier answers in a follow-up prompt's history block ({@link PromptBuilder}). */
  public static List<String> earlierAnswers(String userMessage) {
    int from = userMessage.indexOf(HISTORY);
    if (from < 0) {
      return List.of();
    }
    int to = userMessage.indexOf(QUESTION, from);
    String block = userMessage.substring(from, to < 0 ? userMessage.length() : to);
    List<String> answers = new ArrayList<>();
    for (String line : block.split("\n")) {
      if (line.startsWith(ANSWER)) {
        answers.add(line.substring(ANSWER.length()));
      }
    }
    return answers;
  }

  private record Sentence(
      String text, List<String> words, Set<String> pairs, Set<String> numbers) {}

  private static List<Sentence> sentences(String text) {
    List<Sentence> out = new ArrayList<>();
    Matcher m = SENTENCE.matcher(text == null ? "" : text);
    while (m.find()) {
      String s = m.group().strip();
      List<String> words = new ArrayList<>();
      Matcher w = WORD.matcher(s.toLowerCase(Locale.ROOT));
      while (w.find()) {
        words.add(w.group());
      }
      if (words.size() < 2) {
        continue;
      }
      Set<String> pairs = new HashSet<>();
      Set<String> numbers = new HashSet<>();
      for (int i = 0; i < words.size(); i++) {
        if (NUMBER.matcher(words.get(i)).matches()) {
          numbers.add(words.get(i));
        }
        if (i > 0) {
          pairs.add(words.get(i - 1) + " " + words.get(i));
        }
      }
      out.add(new Sentence(s, words, pairs, numbers));
    }
    return out;
  }

  private static double overlap(Set<String> sentence, Set<String> earlier) {
    long shared = sentence.stream().filter(earlier::contains).count();
    return (double) shared / sentence.size();
  }
}

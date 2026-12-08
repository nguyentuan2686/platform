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
 * words is a repeat when at least {@link #THRESHOLD} of its word pairs (bigrams) appear in one
 * sentence of an earlier answer. Sentences naming different years are never compared: the same
 * verdict wording for another year is new content. Advice sentences count like any other.
 */
public final class ThreadRepeat {

  /** Share of a sentence's word pairs found in one earlier sentence that makes it a repeat. */
  static final double THRESHOLD = 0.6;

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
    List<Sentence> before = new ArrayList<>();
    for (String text : earlier) {
      before.addAll(sentences(text));
    }
    if (before.isEmpty()) {
      return Optional.empty();
    }
    for (Sentence s : sentences(answer)) {
      if (s.words().size() < MIN_WORDS) {
        continue;
      }
      for (Sentence b : before) {
        if (!s.numbers().equals(b.numbers()) && !s.numbers().isEmpty() && !b.numbers().isEmpty()) {
          continue;
        }
        if (overlap(s.pairs(), b.pairs()) >= THRESHOLD) {
          return Optional.of(s.text());
        }
      }
    }
    return Optional.empty();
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

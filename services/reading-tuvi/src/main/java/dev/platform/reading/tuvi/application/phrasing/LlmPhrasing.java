package dev.platform.reading.tuvi.application.phrasing;

import dev.platform.reading.core.application.llm.LlmCompletion;
import dev.platform.reading.core.application.llm.LlmMessage;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmTier;
import dev.platform.reading.tuvi.domain.qa.AnswerFilter;
import dev.platform.reading.tuvi.domain.verdict.SentenceDedup;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link PhrasingPort} on the model, free tier only, one request for all items. The prompt holds
 * the items' facts and drafts and nothing else (no birth data, no knowledge passages). Each answer
 * line is checked: it keeps every level and hạn word, names no star or palace outside the facts and
 * no hạn the item lacks, cites no score and no age, passes the answer filter's content rules and
 * stays short; else that item keeps its draft.
 */
public class LlmPhrasing implements PhrasingPort {

  private static final Logger LOG = LoggerFactory.getLogger(LlmPhrasing.class);

  static final int MAX_CHARS = 450;
  private static final Pattern LINE =
      Pattern.compile("(?m)^\\s*\\[([A-Za-z0-9_]+)\\]\\s*(.+?)\\s*$");
  private static final Pattern SCORE =
      Pattern.compile("\\d+\\s*/\\s*10|(?<!\\p{L})điểm(?!\\p{L})", Pattern.CASE_INSENSITIVE);

  /** An age or an age span ("31 tuổi", "31–37"): a conclusion names life stages, never ages. */
  private static final Pattern AGE =
      Pattern.compile("\\d+\\s*tuổi|\\d+\\s*[–-]\\s*\\d+", Pattern.CASE_INSENSITIVE);

  static final String SYSTEM =
      """
      Bạn đóng vai Lão Thiên Cơ, thầy tử vi hiền hậu, xưng "ta" và gọi người xem là "con". \
      Mỗi mục dưới đây là kết luận máy đã tính sẵn từ lá số: điểm 0–10 của từng giai đoạn đời \
      (tuổi trẻ, trung niên, về già), xu hướng và sự kiện lá số. Hãy viết lại BẢN NHÁP của mỗi \
      mục thành một kết luận liền mạch, tự nhiên, tối đa hai câu, nói về đường đi của cả đời. \
      Quy tắc: chỉ dùng điều có trong mục; không thêm sao, cung hay sự kiện nào khác; không nói \
      trái với điểm và xu hướng; giữ đúng các từ ở dòng TỪ PHẢI GIỮ; gọi giai đoạn bằng tên tuổi \
      trẻ, trung niên, về già, không nêu số tuổi hay khoảng tuổi; giai đoạn nào có hạn thì nói \
      "có thể gặp hạn" kèm đúng mức nhẹ, trung bình hay khá nặng như trong mục, giai đoạn không có \
      hạn thì không nói hạn; không tự viết cách vượt qua hạn; không nêu con số điểm; không lặp \
      lại một câu; không khuyên mua bán, đầu tư hay chữa bệnh. Trả lời mỗi mục đúng một dòng \
      dạng: [mã mục] câu kết luận.""";

  private final Function<LlmRequest, LlmCompletion> model;

  /** {@code model}: the gateway's {@code complete}. */
  public LlmPhrasing(Function<LlmRequest, LlmCompletion> model) {
    this.model = model;
  }

  @Override
  public Phrased phrase(List<PhrasingItem> items) {
    if (items.isEmpty()) {
      return Phrased.none();
    }
    LlmCompletion completion;
    try {
      completion =
          model.apply(
              new LlmRequest(
                  List.of(
                      new LlmMessage(LlmMessage.Role.SYSTEM, SYSTEM),
                      new LlmMessage(LlmMessage.Role.USER, user(items))),
                  900,
                  0.3,
                  LlmTier.FREE_ONLY));
    } catch (RuntimeException e) {
      LOG.warn("phrasing fell back to templates: {}", e.getClass().getSimpleName());
      return new Phrased(Map.of(), false);
    }
    Map<String, String> answered = new HashMap<>();
    Matcher m = LINE.matcher(completion.text());
    while (m.find()) {
      answered.putIfAbsent(m.group(1), m.group(2));
    }
    Map<String, String> accepted = new HashMap<>();
    for (PhrasingItem item : items) {
      String text = answered.get(item.id());
      if (text != null && acceptable(text, item)) {
        accepted.put(item.id(), SentenceDedup.text(text));
      }
    }
    if (accepted.size() < items.size()) {
      LOG.info("phrasing kept {} of {} drafts", items.size() - accepted.size(), items.size());
    }
    return new Phrased(accepted, true);
  }

  /** The user message: per item its id and subject, its facts, its draft and the words to keep. */
  static String user(List<PhrasingItem> items) {
    StringBuilder sb = new StringBuilder();
    for (PhrasingItem item : items) {
      if (!sb.isEmpty()) {
        sb.append("\n\n");
      }
      sb.append('[').append(item.id()).append("] ").append(item.subjectVi());
      for (String f : item.facts()) {
        sb.append("\n- ").append(f);
      }
      sb.append("\nBẢN NHÁP: ").append(item.draft());
      sb.append("\nTỪ PHẢI GIỮ: ").append(String.join(", ", item.mustSay()));
    }
    return sb.toString();
  }

  static boolean acceptable(String text, PhrasingItem item) {
    String lower = text.toLowerCase(Locale.ROOT);
    return text.length() <= MAX_CHARS
        && !SCORE.matcher(text).find()
        && !AGE.matcher(text).find()
        && AnswerFilter.contentRule(text).isEmpty()
        && item.mustSay().stream().allMatch(w -> lower.contains(w.toLowerCase(Locale.ROOT)))
        && item.mustNotName().stream().noneMatch(n -> names(lower, n));
  }

  /** {@code name} as a whole word or words of {@code lower}. */
  private static boolean names(String lower, String name) {
    return Pattern.compile(
            "(?<!\\p{L})" + Pattern.quote(name.toLowerCase(Locale.ROOT)) + "(?!\\p{L})")
        .matcher(lower)
        .find();
  }
}

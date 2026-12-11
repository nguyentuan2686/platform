package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.qa.QuestionScope.Decision;
import dev.platform.reading.tuvi.domain.qa.QuestionScope.Scope;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QuestionScopeTest {

  @ParameterizedTest(name = "{1} <- {0}")
  @CsvSource(
      delimiter = '|',
      value = {
        // chat 2026-12-11: a greeting and two complaints were each answered with a love reading
        "Lô, đang làm gì đấy | CHITCHAT",
        "Mịa, nói gì vậy | CHITCHAT",
        "Tào lao, toàn nói linh tinh | CHITCHAT",
        "tử vi gì mà tào lao thế | CHITCHAT",
        "xin chào thầy | CHITCHAT",
        "cảm ơn thầy nhiều | CHITCHAT",
        "alo co ai khong | CHITCHAT",
        // a greeting or a complaint next to a real question stays a question
        "chào thầy, năm nay sự nghiệp con thế nào | IN_SCOPE",
        "năm nay làm ăn tào lao quá, sang năm có khá hơn không | IN_SCOPE",
        "thầy ơi bao giờ con lấy chồng | IN_SCOPE",
        "con lo lắng quá | AMBIGUOUS",
        "con nên làm gì bây giờ | AMBIGUOUS",
        // keyboard noise, a non-Vietnamese line or one word repeated (owner questions 2026-12-11)
        "abc zya | CHITCHAT",
        "asdfgh | CHITCHAT",
        "hi hi hi hi hi | CHITCHAT",
        "ê ê ê ê ê | CHITCHAT",
        "how are you | CHITCHAT",
        "where are you from | CHITCHAT",
        "nay ăn cá được không | DAILY_TRIVIA",
        "mai tôi có nên mang ô không | DAILY_TRIVIA",
        "mai co nen mang ao mua khong | DAILY_TRIVIA",
        "viết giúp tôi cái CV xin việc | OUT_OF_SCOPE",
        "tôi có nên viết đơn ly hôn không | IN_SCOPE",
        // typed without diacritics, teen code or a short follow-up: still a question
        "nam nay toi co binh an khong | IN_SCOPE",
        "con muon hoi ve chuyen gia dinh | IN_SCOPE",
        "ck t dc ko | IN_SCOPE",
        "ke them di | AMBIGUOUS",
        "khi nào tôi cưới | IN_SCOPE",
        // an intent or an anchor wins over the trivia and domain lexicons
        "hôm nay ăn gì để thăng chức nhanh | IN_SCOPE",
        "có nên chuyển việc sang làm code không | IN_SCOPE",
        "mua quà gì tặng bạn gái | IN_SCOPE",
        // review 2026-11-29: false refusals the old order produced
        "Tóm tắt lá số của tôi | IN_SCOPE",
        "Sự nghiệp của tôi nên đi theo con đường nào? | IN_SCOPE",
        "nam nay toi co binh an ca nam khong | IN_SCOPE",
        "binh an sang nam | IN_SCOPE",
        "Vận hạn năm nay của tôi, tin tức gì tốt không | IN_SCOPE",
        "Tôi tuổi Dần năm nay sức khỏe thế nào, nhiệt độ thất thường | IN_SCOPE",
        "Số tôi có giàu không hay cả đời chỉ đủ ăn cơm | IN_SCOPE",
        // review 2026-11-29: a task beats a bare intent word without a tử vi term
        "viết code python sắp xếp mảng, à tôi sắp phỏng vấn | OUT_OF_SCOPE",
        "Viết email xin việc giúp tôi bằng tiếng Anh | OUT_OF_SCOPE",
        "Đậu phụ rán có ngon không | OUT_OF_SCOPE",
        // the domain and trivia lexicons, no anchor and no intent
        "hôm nay trời mưa có nên mặc áo mưa | OUT_OF_SCOPE",
        "hôm nay tôi ăn cá có tốt không | DAILY_TRIVIA",
        "hom nay an ca co tot khong | DAILY_TRIVIA",
        // "bình an cả ngày" is no meal (and bình an itself is a time/area anchor)
        "toi binh an ca ngay | IN_SCOPE",
        // anchors without an intent
        "năm 2027 của tôi ra sao | IN_SCOPE",
        "tuổi tôi hợp với tuổi nào | IN_SCOPE",
        // common words that are not anchors on their own
        "sao tôi buồn thế | AMBIGUOUS",
        "công ty vận chuyển nào tốt | AMBIGUOUS",
        "ký hợp đồng này nhé | AMBIGUOUS",
        "nhà cung cấp nào rẻ | AMBIGUOUS",
        "con buồn quá thầy ạ | AMBIGUOUS"
      })
  void decides_by_precedence(String question, Scope expected) {
    assertThat(QuestionScope.decide(question)).isEqualTo(expected);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      value = {
        "lá số của tôi thế nào | true",
        "năm nay tình duyên của tôi | true",
        // eval 2026-12-08: refused as off-topic by the model, plainly tử vi questions
        "Tôi có số lấy chồng muộn không? | true",
        "Điểm mạnh điểm yếu của tôi là gì? | true",
        "Tính cách của tôi thế nào? | true",
        "Mẹ chồng có khó tính với tôi không? | true",
        // an intent word alone: the model may still rule it out
        "crush có thích con không | false",
        "Đậu phụ thì sao | false"
      })
  void anchored_says_whether_a_tu_vi_term_or_time_word_was_present(String q, boolean anchored) {
    Decision d = QuestionScope.decision(q);
    assertThat(d.anchored()).isEqualTo(anchored);
  }

  @ParameterizedTest
  @CsvSource({
    "IN_SCOPE,in_scope",
    "DAILY_TRIVIA,daily_trivia",
    "OUT_OF_SCOPE,out_of_scope",
    "CHITCHAT,chitchat"
  })
  void wire_is_the_lowercase_label(Scope scope, String wire) {
    assertThat(scope.wire()).isEqualTo(wire);
  }
}

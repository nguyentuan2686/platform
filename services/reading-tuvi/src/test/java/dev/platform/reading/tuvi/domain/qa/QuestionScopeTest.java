package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.qa.QuestionScope.Scope;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QuestionScopeTest {

  @ParameterizedTest(name = "{1} <- {0}")
  @CsvSource(
      delimiter = '|',
      value = {
        // a life event always wins, even next to a trivia or off-topic word
        "hôm nay ăn gì để thăng chức nhanh | IN_SCOPE",
        "có nên chuyển việc sang làm code không | IN_SCOPE",
        // off-topic before trivia
        "hôm nay trời mưa có nên mặc áo mưa | OUT_OF_SCOPE",
        "hôm nay tôi ăn cá có tốt không | DAILY_TRIVIA",
        // trivia beats a broad area (love) and weak anchors (hôm nay)
        "mua quà gì tặng bạn gái | DAILY_TRIVIA",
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

  @ParameterizedTest
  @CsvSource({"IN_SCOPE,in_scope", "DAILY_TRIVIA,daily_trivia", "OUT_OF_SCOPE,out_of_scope"})
  void wire_is_the_lowercase_label(Scope scope, String wire) {
    assertThat(scope.wire()).isEqualTo(wire);
  }
}

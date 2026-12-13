package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ThreadSubjectTest {

  static final String FOUNDER = "Năm sau tôi mở công ty riêng có thuận không";

  @Test
  void a_follow_up_that_only_points_back_carries_the_earlier_subject() {
    ThreadSubject s = ThreadSubject.of("Việc này về lâu dài có ổn không", List.of(FOUNDER));

    assertThat(s.carries()).isTrue();
    assertThat(s.carried()).isEqualTo(FOUNDER);
    assertThat(s.selection()).isEqualTo("Việc này về lâu dài có ổn không " + FOUNDER);
    assertThat(s.founder()).isTrue();
    assertThat(QuestionIntent.detect(s.selection()).palaces()).contains("QuanLoc", "TaiBach");
  }

  @Test
  void the_latest_earlier_question_with_a_subject_is_carried() {
    ThreadSubject s =
        ThreadSubject.of(
            "Con đường này về sau thế nào",
            List.of("Tình duyên của tôi ra sao", FOUNDER, "Kể thêm đi"));

    assertThat(s.carried()).isEqualTo(FOUNDER);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Còn chuyện tình cảm của tôi thì sao",
        "Sức khỏe tôi về sau thế nào",
        "Tính cách tôi thế nào",
        "Tôi có nên chuyển việc không"
      })
  void a_follow_up_with_its_own_subject_keeps_it(String q) {
    ThreadSubject s = ThreadSubject.of(q, List.of(FOUNDER));

    assertThat(s.carries()).as(q).isFalse();
    assertThat(s.selection()).as(q).isEqualTo(q);
    assertThat(s.founder()).as(q).isFalse();
  }

  @Test
  void a_self_question_that_points_back_carries() {
    assertThat(ThreadSubject.of("Tương lai của việc này ra sao", List.of(FOUNDER)).carries())
        .isTrue();
  }

  @Test
  void nothing_to_carry_keeps_the_follow_up() {
    ThreadSubject s = ThreadSubject.of("Kể thêm đi", List.of("Kể cho tôi nghe đi"));

    assertThat(s.carries()).isFalse();
    assertThat(s.selection()).isEqualTo("Kể thêm đi");
    assertThat(ThreadSubject.of(null, List.of()).selection()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Tôi có nên khởi nghiệp không",
        "kinh doanh online có ổn không",
        "Năm sau làm startup được không",
        "toi co nen mo cong ty khong",
        "Tôi muốn làm chủ"
      })
  void founder_wording_is_detected(String q) {
    assertThat(ThreadSubject.own(q).founder()).as(q).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"Tôi có được thăng chức không", "Công việc năm nay ra sao", "Kể thêm"})
  void a_job_question_is_not_a_founder_one(String q) {
    assertThat(ThreadSubject.own(q).founder()).as(q).isFalse();
  }

  /** Manual test 2026-12-13 (FB7): "công việc năm 2028" in a founder thread lost Tài Bạch. */
  @Test
  void a_business_area_follow_up_in_a_founder_thread_stays_a_founder_question() {
    ThreadSubject s = ThreadSubject.of("Còn công việc năm 2028 thì sao", List.of(FOUNDER));

    assertThat(s.founder()).isTrue();
    assertThat(s.carried()).isEqualTo(FOUNDER);
    assertThat(QuestionIntent.detect(s.selection()).palaces()).contains("QuanLoc", "TaiBach");
    // its own palaces still rank first
    assertThat(QuestionIntent.detect(s.selection()).palaces().getFirst()).isEqualTo("QuanLoc");
  }

  @Test
  void another_area_in_a_founder_thread_is_its_own_question() {
    ThreadSubject s = ThreadSubject.of("Còn sức khỏe của tôi năm sau thì sao", List.of(FOUNDER));

    assertThat(s.founder()).isFalse();
    assertThat(s.carries()).isFalse();
  }

  /** Manual test 2026-12-13 (FA4): each "kể thêm" reads one passage further down. */
  @Test
  void tell_me_more_counts_how_far_the_thread_has_gone() {
    assertThat(ThreadSubject.own(FOUNDER).more()).isZero();
    assertThat(ThreadSubject.of("Kể thêm đi", List.of(FOUNDER)).more()).isEqualTo(1);
    assertThat(ThreadSubject.of("còn gì nữa không", List.of(FOUNDER, "Kể thêm đi")).more())
        .isEqualTo(2);
    assertThat(ThreadSubject.of("noi them chut nua di", List.of(FOUNDER)).more()).isEqualTo(1);
    assertThat(ThreadSubject.of("Việc này về lâu dài có ổn không", List.of(FOUNDER)).more())
        .isZero();
  }
}

package dev.platform.reading.core.application.site;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

class QaSitePluginDefaultsTest {

  @SuppressWarnings("unchecked")
  private final QaSitePlugin<String> site = mock(QaSitePlugin.class, CALLS_REAL_METHODS);

  @Test
  void a_site_answers_under_the_chip_and_keeps_follow_ups_paid_only_unless_it_says_otherwise() {
    assertThat(site.answeredTopic("chip", "any question", "en")).isEqualTo("chip");
    assertThat(site.freeFollowUps()).isFalse();
  }
}

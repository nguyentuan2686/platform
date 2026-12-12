package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountContactUseCaseTest {

  final AccountRepositoryPort accounts = mock(AccountRepositoryPort.class);
  final AccountContactUseCase useCase = new AccountContactUseCase(accounts);
  final UUID id = UUID.randomUUID();

  @Test
  void a_verified_email_of_the_same_site_is_returned() {
    when(accounts.siteOf(id)).thenReturn(Optional.of(Site.FIND));
    when(accounts.findEmail(id)).thenReturn(Optional.of(new Email("a@example.test")));

    assertThat(useCase.verifiedEmail(id, Site.FIND).value()).isEqualTo("a@example.test");
  }

  @Test
  void another_site_no_email_or_an_unknown_account_is_not_found() {
    when(accounts.siteOf(id)).thenReturn(Optional.of(Site.TUVI));
    when(accounts.findEmail(id)).thenReturn(Optional.of(new Email("a@example.test")));
    assertThatThrownBy(() -> useCase.verifiedEmail(id, Site.FIND))
        .isInstanceOf(AccountNotFoundException.class);

    when(accounts.siteOf(id)).thenReturn(Optional.of(Site.FIND));
    when(accounts.findEmail(id)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> useCase.verifiedEmail(id, Site.FIND))
        .isInstanceOf(AccountNotFoundException.class);

    UUID unknown = UUID.randomUUID();
    when(accounts.siteOf(unknown)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> useCase.verifiedEmail(unknown, Site.FIND))
        .isInstanceOf(AccountNotFoundException.class);
  }
}

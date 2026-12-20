package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.adapter.out.crypto.AesGcmBirthCipherAdapter;
import dev.platform.identity.domain.BirthData;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.ProfileLockedException;
import dev.platform.identity.domain.ProfileValidationException;
import dev.platform.identity.domain.Relation;
import dev.platform.identity.domain.RelativeLockedException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class RelativeUseCaseTest {

  static final BirthData SON = new BirthData("2015-06-01T08:00", "Asia/Ho_Chi_Minh", "male");
  static final BirthData MOTHER = new BirthData("1965-02-10T23:30", null, "female");
  static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

  InMemoryPorts.Relatives relatives = new InMemoryPorts.Relatives();
  InMemoryPorts.Profiles accountLock = new InMemoryPorts.Profiles();
  MagicLinkUseCaseTest.MutableClock clock = new MagicLinkUseCaseTest.MutableClock(NOW);
  RelativeUseCase useCase;
  UUID account = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    String key =
        Base64.getEncoder()
            .encodeToString("local-test-profile-enc-key-00000".getBytes(StandardCharsets.UTF_8));
    useCase =
        new RelativeUseCase(
            relatives,
            accountLock,
            new AesGcmBirthCipherAdapter(key, new SecureRandom()),
            clock,
            TransactionOperations.withoutTransaction());
  }

  private static RelativeCommand son(String label) {
    return new RelativeCommand(Relation.CON_TRAI, label, SON, Calendar.VN);
  }

  private static RelativeCommand mother() {
    return new RelativeCommand(Relation.ME, "Mẹ", MOTHER, Calendar.VN);
  }

  @Test
  void create_stores_the_birth_encrypted_and_lists_it_back() {
    RelativeView created = useCase.create(account, son("Minh"));

    assertThat(useCase.list(account)).containsExactly(created);
    assertThat(useCase.get(account, created.id()).birth()).isEqualTo(SON);
    assertThat(created.locked()).isFalse();
    StoredRelative stored = relatives.rows.get(created.id());
    assertThat(new String(stored.birthEnc(), StandardCharsets.ISO_8859_1))
        .doesNotContain("2015-06-01");
    assertThat(stored.keyId()).isEqualTo(1);
    assertThat(accountLock.lockCalls).containsExactly(account);
  }

  @Test
  void createThird_isFull() {
    useCase.create(account, son("Minh"));
    useCase.create(account, mother());

    assertThatThrownBy(() -> useCase.create(account, son("Nam")))
        .isInstanceOf(RelativesFullException.class);
    assertThat(useCase.list(account)).hasSize(2);
  }

  @Test
  void create_rejects_a_relation_that_contradicts_the_gender() {
    assertThatThrownBy(
            () -> useCase.create(account, new RelativeCommand(Relation.ME, "Mẹ", SON, Calendar.VN)))
        .isInstanceOf(ProfileValidationException.class)
        .hasMessage("relation_gender_mismatch");
    assertThat(relatives.rows).isEmpty();
  }

  @Test
  void deleteLocked_conflict() {
    RelativeView created = useCase.create(account, son("Minh"));
    useCase.lockBirth(account, created.id(), NOW);

    assertThatThrownBy(() -> useCase.delete(account, created.id()))
        .isInstanceOf(RelativeLockedException.class);
    assertThat(useCase.list(account)).hasSize(1);
  }

  @Test
  void deleteUnlocked_ok() {
    RelativeView created = useCase.create(account, son("Minh"));

    useCase.delete(account, created.id());

    assertThat(useCase.list(account)).isEmpty();
  }

  @Test
  void delete_of_an_unknown_id_is_not_found() {
    assertThatThrownBy(() -> useCase.delete(account, UUID.randomUUID()))
        .isInstanceOf(ProfileNotFoundException.class);
  }

  @Test
  void getOther_isNotFound() {
    RelativeView theirs = useCase.create(UUID.randomUUID(), son("Minh"));

    assertThatThrownBy(() -> useCase.get(account, theirs.id()))
        .isInstanceOf(ProfileNotFoundException.class);
    assertThatThrownBy(() -> useCase.update(account, theirs.id(), son("X")))
        .isInstanceOf(ProfileNotFoundException.class);
    assertThatThrownBy(() -> useCase.delete(account, theirs.id()))
        .isInstanceOf(ProfileNotFoundException.class);
    assertThatThrownBy(() -> useCase.lockBirth(account, theirs.id(), NOW))
        .isInstanceOf(ProfileNotFoundException.class);
    assertThat(useCase.owns(account, theirs.id())).isFalse();
    assertThat(useCase.owns(account, UUID.randomUUID())).isFalse();
  }

  @Test
  void owns_is_true_for_the_accounts_own_relative() {
    RelativeView created = useCase.create(account, son("Minh"));

    assertThat(useCase.owns(account, created.id())).isTrue();
  }

  @Test
  void updateLockedLabel_ok() {
    RelativeView created = useCase.create(account, son("Minh"));
    useCase.lockBirth(account, created.id(), NOW);

    RelativeView renamed = useCase.update(account, created.id(), son("Bé Minh"));

    assertThat(renamed.label()).isEqualTo("Bé Minh");
    assertThat(renamed.locked()).isTrue();
    assertThat(useCase.get(account, created.id()).label()).isEqualTo("Bé Minh");
  }

  @Test
  void update_after_the_lock_refuses_birth_and_relation_changes() {
    RelativeView created = useCase.create(account, son("Minh"));
    useCase.lockBirth(account, created.id(), NOW);

    assertThatThrownBy(
            () ->
                useCase.update(
                    account,
                    created.id(),
                    new RelativeCommand(
                        Relation.CON_TRAI,
                        "Minh",
                        new BirthData("2016-06-01T08:00", null, "male"),
                        Calendar.VN)))
        .isInstanceOf(ProfileLockedException.class);
    assertThatThrownBy(
            () ->
                useCase.update(
                    account,
                    created.id(),
                    new RelativeCommand(Relation.ANH, "Minh", SON, Calendar.VN)))
        .isInstanceOf(RelativeLockedException.class);
  }

  @Test
  void update_before_the_lock_changes_everything() {
    RelativeView created = useCase.create(account, son("Minh"));

    RelativeView updated = useCase.update(account, created.id(), mother());

    assertThat(updated.relation()).isEqualTo(Relation.ME);
    assertThat(useCase.get(account, created.id()).birth()).isEqualTo(MOTHER);
  }

  @Test
  void lockBirth_keeps_the_first_lock_time() {
    RelativeView created = useCase.create(account, son("Minh"));

    useCase.lockBirth(account, created.id(), NOW);
    useCase.lockBirth(account, created.id(), NOW.plusSeconds(60));

    assertThat(relatives.lockedAt.get(created.id())).isEqualTo(NOW);
    assertThat(useCase.get(account, created.id()).locked()).isTrue();
  }

  @Test
  void views_and_commands_are_redacted() {
    RelativeView created = useCase.create(account, son("Minh"));

    assertThat(created.toString()).doesNotContain("2015").doesNotContain("Minh");
    assertThat(son("Minh").toString()).doesNotContain("2015").doesNotContain("Minh");
    assertThat(relatives.rows.get(created.id()).toString()).doesNotContain("Minh");
  }
}

package dev.platform.identity.application;

import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Single-use links mailed to an account (table account_token); only the SHA-256 is stored. */
public interface AccountTokenRepositoryPort {

  enum Purpose {
    VERIFY_EMAIL("verify_email"),
    RESET_PASSWORD("reset_password");

    private final String id;

    Purpose(String id) {
      this.id = id;
    }

    public String id() {
      return id;
    }
  }

  /** Serializes mail requests for one account until the surrounding transaction ends. */
  void lock(UUID accountId);

  void save(PendingToken token);

  List<Instant> requestTimesSince(UUID accountId, Instant since);

  long countForClientSince(ClientKey client, Instant since);

  long countSince(Instant since);

  /** The unused, unexpired token, without using it. */
  Optional<Redeemable> find(byte[] tokenSha256, Purpose purpose, Instant now);

  /** Marks the token used; false when it was used, expired or never existed. */
  boolean consume(byte[] tokenSha256, Purpose purpose, Instant now);

  record PendingToken(
      byte[] tokenSha256,
      UUID accountId,
      Purpose purpose,
      Email email,
      ClientKey client,
      Instant createdAt,
      Instant expiresAt) {

    @Override
    public String toString() {
      return "PendingToken[redacted]";
    }
  }

  record Redeemable(UUID accountId, Email email) {

    @Override
    public String toString() {
      return "Redeemable[redacted]";
    }
  }
}

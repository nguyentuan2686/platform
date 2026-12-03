package dev.platform.identity.application;

import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MagicLinkRepositoryPort {

  /** Serializes concurrent requests for one email on one site until the transaction ends. */
  void lock(Site site, Email email);

  void save(PendingMagicLink link);

  /** Creation times of links sent to the email on the site after {@code since}. */
  List<Instant> requestTimesSince(Site site, Email email, Instant since);

  /** Number of links requested by the client after {@code since} (the per-client cap). */
  long countForClientSince(ClientKey client, Instant since);

  /** Number of links sent to any address after {@code since} (the global daily cap). */
  long countSince(Instant since);

  /**
   * Atomically marks an unused, unexpired link of the site as used and returns it; empty otherwise
   * (a link of the other site stays unused).
   */
  Optional<ConsumedMagicLink> consume(byte[] tokenSha256, Site site, Instant now);
}

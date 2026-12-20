package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.UpstreamUnavailableException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * identity-svc: sessions, the chart profile, relatives and credits. Every method throws {@link
 * UpstreamUnavailableException} ({@code identity}) on a timeout, an I/O error or an unexpected
 * status.
 */
public interface IdentityPort extends dev.platform.reading.core.application.qa.IdentityPort {

  /** The caller's birth data; empty when there is no profile yet. */
  Optional<Birth> profile(String bearer);

  /** The relatives saved on the caller's account, oldest first; empty for a guest. */
  List<Relative> relatives(String bearer);

  /** One relative of the caller's account; empty for an unknown id or one of another account. */
  Optional<Relative> relative(String bearer, UUID id);

  /** Whether the caller's account has an active family pass ({@code family} feature). */
  boolean hasFamily(String bearer);

  /**
   * A saved relative: {@code relation} is the wire code ({@code con_trai}, {@code me}...), {@code
   * label} the name the caller gave. {@code toString} is redacted (name and birth data).
   */
  record Relative(UUID id, String relation, String label, Birth birth) {
    @Override
    public String toString() {
      return "Relative[id=" + id + ", relation=" + relation + "]";
    }
  }
}

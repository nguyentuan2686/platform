package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.UpstreamUnavailableException;
import java.util.Optional;

/**
 * identity-svc: sessions, the chart profile and credits. Every method throws {@link
 * UpstreamUnavailableException} ({@code identity}) on a timeout, an I/O error or an unexpected
 * status.
 */
public interface IdentityPort extends dev.platform.reading.core.application.qa.IdentityPort {

  /** The caller's birth data; empty when there is no profile yet. */
  Optional<Birth> profile(String bearer);
}

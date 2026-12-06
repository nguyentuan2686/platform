package dev.platform.readingastro.application;

import dev.platform.readingastro.domain.AstroFacts.Natal;
import dev.platform.readingastro.domain.AstroFacts.Transits;
import java.time.LocalDate;

public final class ReadingSources {
  private ReadingSources() {}

  public record Birth(
      String birth, String zone, double lat, double lon, boolean timeKnown, String houseSystem) {
    @Override
    public String toString() {
      return "Birth[redacted]";
    }
  }

  public interface Profiles {
    Birth load(String authorization);
  }

  public interface Charts {
    Natal natal(Birth birth);

    Transits transits(Birth birth, LocalDate date, String viewerZone);
  }

  public static final class Failure extends RuntimeException {
    public enum Kind {
      UNAUTHORIZED,
      MISSING_PROFILE,
      INVALID_INPUT,
      UNAVAILABLE
    }

    private final Kind kind;

    public Failure(Kind kind) {
      super(kind.name());
      this.kind = kind;
    }

    public Kind kind() {
      return kind;
    }
  }
}

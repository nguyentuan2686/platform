package dev.platform.identity.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * An account's spendable state: the credit balance, its passes and the pass ledger entries of the
 * current day (consumes are -1, refunds +1).
 */
public record Entitlements(int credits, List<PassState> passes, List<PassUse> passUses) {

  /** Hidden fair-use cap of the year passes (YEAR and FAMILY_YEAR). */
  public static final int YEAR_DAILY_CAP = 30;

  public Entitlements {
    passes = List.copyOf(passes);
    passUses = List.copyOf(passUses);
  }

  public record PassState(
      UUID id,
      PassKind kind,
      Instant startsAt,
      Instant endsAt,
      Integer questionsIncluded,
      int questionsUsed) {

    public boolean activeAt(Instant now) {
      return !now.isBefore(startsAt) && now.isBefore(endsAt);
    }

    /** Null means unlimited. */
    public Integer questionsLeft() {
      return questionsIncluded == null ? null : Math.max(0, questionsIncluded - questionsUsed);
    }
  }

  public record PassUse(UUID passId, int delta, Instant at) {}

  /** The start of the calendar day containing {@code now} in {@code zone}. */
  public static Instant startOfDay(Instant now, ZoneId zone) {
    return now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
  }

  /**
   * Source order: active year pass (YEAR or FAMILY_YEAR, unless its daily cap is hit), active month
   * pass (MONTH or FAMILY_MONTH) with questions left (earliest ending first), credits.
   */
  public ConsumeDecision decide(Instant now, ZoneId zone) {
    return decide(now, zone, false);
  }

  private int usedToday(PassState pass, Instant now, ZoneId zone) {
    Instant from = startOfDay(now, zone);
    Instant to = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant();
    return passUses.stream()
        .filter(u -> u.passId().equals(pass.id()))
        .filter(u -> !u.at().isBefore(from) && u.at().isBefore(to))
        .mapToInt(u -> -u.delta())
        .sum();
  }

  /**
   * With {@code familyOnly} only a family pass pays (FAMILY_YEAR, then FAMILY_MONTH with questions
   * left); credits and plain passes never do.
   */
  public ConsumeDecision decide(Instant now, ZoneId zone, boolean familyOnly) {
    List<PassState> yearlies =
        passes.stream()
            .filter(p -> p.kind().yearly() && p.activeAt(now) && (!familyOnly || p.kind().family()))
            .sorted(Comparator.comparing((PassState p) -> p.kind().family() ? 1 : 0))
            .toList();
    if (!yearlies.isEmpty()) {
      // The preferred pass first; when it is at its daily cap the next one may still cover.
      for (PassState yearly : yearlies) {
        if (usedToday(yearly, now, zone) < YEAR_DAILY_CAP) {
          return new ConsumeDecision.Use(CreditSource.PASS, yearly.id());
        }
      }
      return new ConsumeDecision.Denied("daily_cap");
    }
    Optional<PassState> monthly =
        passes.stream()
            .filter(
                p ->
                    !p.kind().yearly()
                        && (!familyOnly || p.kind().family())
                        && p.activeAt(now)
                        && p.questionsLeft() > 0)
            .min(Comparator.comparing(PassState::endsAt));
    if (monthly.isPresent()) {
      return new ConsumeDecision.Use(CreditSource.PASS, monthly.get().id());
    }
    if (familyOnly) {
      return new ConsumeDecision.Denied("family_pass_required");
    }
    if (credits > 0) {
      return new ConsumeDecision.Use(CreditSource.CREDIT, null);
    }
    return new ConsumeDecision.Denied("no_credits");
  }

  /** An active FAMILY_YEAR, or an active FAMILY_MONTH with questions left. */
  public boolean hasActiveFamily(Instant now) {
    return passes.stream()
        .anyMatch(
            p ->
                p.kind().family()
                    && p.activeAt(now)
                    && (p.kind() == PassKind.FAMILY_YEAR || p.questionsLeft() > 0));
  }

  /** The pass to show: an active year pass, else the active month pass ending first. */
  public Optional<PassState> activePass(Instant now) {
    return passes.stream()
        .filter(p -> p.activeAt(now))
        .min(
            Comparator.comparing((PassState p) -> p.kind().yearly() ? 0 : 1)
                .thenComparing(PassState::endsAt));
  }
}

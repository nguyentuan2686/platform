package dev.platform.findsvc.domain.profile;

import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PurposeKind;
import java.time.Year;

/** Who may post what: 16-17 only study or activity purposes, 18+ everything. */
public final class AgePolicy {

  private static final int ADULT = 18;

  private AgePolicy() {}

  public static boolean mayPost(
      FindProfile profile, PostDomain domain, PurposeKind kind, Year now) {
    if (profile.age(now) >= ADULT) {
      return true;
    }
    return domain == PostDomain.PURPOSE
        && (kind == PurposeKind.STUDY || kind == PurposeKind.ACTIVITY);
  }
}

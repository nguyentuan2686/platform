package dev.platform.reading.tuvi.application.phrasing;

import java.util.List;

/**
 * Words computed conclusions (scores, trend and chart facts) naturally, never adding to them. The
 * convention every caller follows: compute first, build a {@link PhrasingItem} with only those
 * facts and a template draft, show the accepted wording or else the draft.
 */
public interface PhrasingPort {

  /** No model: every item keeps its draft. */
  PhrasingPort NONE = items -> Phrased.none();

  Phrased phrase(List<PhrasingItem> items);
}

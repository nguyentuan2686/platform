"use client";

import { useActionState, useRef } from "react";
import { reviewAction, type ReviewState } from "@/app/vi/quan-tri/hoi-dap/actions";
import type { Rating } from "@/lib/qaAdmin";

const LABEL: Record<Rating, string> = { good: "Tốt", bad: "Kém" };

/**
 * "Tốt" / "Kém" with a note. The note comes back from the action state (key + defaultValue), so React 19's reset after
 * the action shows the saved note, or the typed one after an error.
 */
export function ReviewForm({ readingId, rating, note }: { readingId: string; rating: Rating | null; note: string }) {
  const [state, action, pending] = useActionState<ReviewState, FormData>(reviewAction, { rating, note, n: 0 });
  // The clicked button writes its rating here before the submit (a submitter's own name/value did not reach the
  // server action in Chromium), so the action always gets the rating that was clicked.
  const chosen = useRef<HTMLInputElement>(null);
  return (
    <form action={action} className="admin-form qa-review" key={state.n}>
      <input type="hidden" name="id" value={readingId} />
      <input type="hidden" name="rating" ref={chosen} defaultValue="" />
      <p className="s">
        Đánh giá: <b>{state.rating ? LABEL[state.rating] : "chưa có"}</b>
      </p>
      <div className="field">
        <label htmlFor="qa-review-note">Nhận xét của bạn</label>
        <textarea id="qa-review-note" name="note" className="in" rows={3} maxLength={1000} defaultValue={state.note} />
      </div>
      <div className="qa-review-buttons">
        {(["good", "bad"] as const).map((r) => (
          <button
            key={r}
            type="submit"
            className="tag"
            aria-pressed={state.rating === r}
            disabled={pending}
            onClick={() => {
              if (chosen.current) chosen.current.value = r;
            }}
          >
            {LABEL[r]}
          </button>
        ))}
      </div>
      {state.ok && (
        <p className="admin-ok" aria-live="polite">
          {state.ok}
        </p>
      )}
      {state.error && (
        <p className="field-error" role="alert">
          {state.error}
        </p>
      )}
    </form>
  );
}

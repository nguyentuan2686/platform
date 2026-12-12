"use client";

import { useRef, type KeyboardEvent } from "react";
import { joinSegments, splitSegments, typeIntoSegments } from "../dateInput";

export type Segment = { label: string; placeholder: string; len: number };

/**
 * A value typed in segments with fixed separators (dd / mm / yyyy, hh : mm). Digits jump to the next
 * segment when one is full; backspace in an empty segment goes back to the previous one. The joined
 * value is posted under `name` from a hidden input, so the form reads one field.
 */
export function SegmentedInput({
  name,
  segments,
  sep,
  value,
  onChange,
  maxFirst,
  invalid,
  describedBy,
  idPrefix,
  onBlur,
  disabled,
}: {
  name: string;
  segments: Segment[];
  sep: string;
  value: string;
  onChange: (v: string) => void;
  maxFirst?: number[];
  invalid?: boolean;
  describedBy?: string;
  idPrefix: string;
  onBlur?: () => void;
  /** Disables every segment and the hidden input (a disabled field is not posted). */
  disabled?: boolean;
}) {
  const refs = useRef<(HTMLInputElement | null)[]>([]);
  const parts = splitSegments(value, sep, segments.length);
  const lens = segments.map((s) => s.len);

  const focusAt = (i: number, atEnd = true) => {
    const el = refs.current[i];
    if (!el) return;
    el.focus();
    if (atEnd) {
      const n = el.value.length;
      el.setSelectionRange?.(n, n);
    }
  };

  // A deferred jump only moves the caret while it is still in this group: by the next frame the
  // visitor may already be in another field, and pulling them back would drop what they type there.
  const focusLater = (i: number) =>
    requestAnimationFrame(() => {
      if (refs.current.includes(document.activeElement as HTMLInputElement)) focusAt(i);
    });

  // The forward jump is immediate: a key typed before the next frame must land in the next segment,
  // not in the full one (it would spill over and overwrite what the next segment already has).
  const type = (i: number, raw: string) => {
    const r = typeIntoSegments(parts, i, raw, lens, maxFirst);
    onChange(joinSegments(r.parts, sep));
    if (r.focus !== i) focusAt(r.focus);
  };

  const onKey = (i: number, e: KeyboardEvent<HTMLInputElement>) => {
    const el = e.currentTarget;
    const atStart = el.selectionStart === 0 && el.selectionEnd === 0;
    if (e.key === "Backspace" && i > 0 && (parts[i] === "" || atStart)) {
      e.preventDefault();
      const prev = [...parts];
      prev[i - 1] = prev[i - 1].slice(0, -1);
      onChange(joinSegments(prev, sep));
      focusLater(i - 1);
    } else if (e.key === "ArrowLeft" && i > 0 && atStart) {
      e.preventDefault();
      focusAt(i - 1);
    } else if (e.key === "ArrowRight" && i < segments.length - 1 && el.selectionStart === el.value.length) {
      e.preventDefault();
      focusAt(i + 1, false);
    } else if (sep && e.key === sep && i < segments.length - 1 && parts[i] !== "") {
      e.preventDefault(); // typing the separator by habit: pad and move on
      if (parts[i].length === 1 && segments[i].len === 2) type(i, `0${parts[i]}`);
      focusAt(i + 1, false);
    }
  };

  // A one-digit day, month, hour or minute is padded when the visitor leaves it.
  // `live` is the field's own value: on a jump the blur fires mid-keystroke, before this render's
  // `parts` hold the digit just typed, and padding the stale "1" would overwrite "15" with "01".
  const pad = (i: number, live: string) => {
    if (live.length === 1 && parts[i] === live && segments[i].len === 2) {
      const next = [...parts];
      next[i] = `0${parts[i]}`;
      onChange(joinSegments(next, sep));
    }
  };

  return (
    <div className="seg-input" data-invalid={invalid ? "true" : undefined} data-disabled={disabled ? "true" : undefined}>
      {segments.map((s, i) => (
        <span key={s.label} className="seg-part">
          {i > 0 && (
            <span className="seg-sep" aria-hidden="true">
              {sep}
            </span>
          )}
          <input
            ref={(el) => {
              refs.current[i] = el;
            }}
            id={`${idPrefix}-${i}`}
            aria-label={s.label}
            value={parts[i]}
            placeholder={s.placeholder}
            inputMode="numeric"
            disabled={disabled}
            autoComplete="off"
            // Wide enough for the placeholder too ("phút" is 4 letters for a 2-digit field).
            size={Math.max(s.len, s.placeholder.length) + 1}
            style={{ width: `${Math.max(s.len, s.placeholder.length) + 1.4}ch` }}
            aria-invalid={invalid ? true : undefined}
            aria-describedby={describedBy}
            onChange={(e) => type(i, e.target.value)}
            onKeyDown={(e) => onKey(i, e)}
            onBlur={(e) => {
              pad(i, e.currentTarget.value);
              onBlur?.();
            }}
            onFocus={(e) => e.currentTarget.select()}
          />
        </span>
      ))}
      <input type="hidden" name={name} value={joinSegments(parts, sep)} disabled={disabled} />
    </div>
  );
}

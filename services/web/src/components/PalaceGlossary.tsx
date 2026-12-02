import { PALACE_LABELS, splitReading } from "@/lib/palaces";
import type { Section } from "@/lib/types";

/**
 * What each palace means in general (the same for everyone), in one shared place, so the reading's
 * palace topics carry only what this chart says. Text from the reading's first line per palace.
 */
export function PalaceGlossary({ sections }: { sections: Section[] }) {
  const entries = splitReading(sections).glossary;
  if (entries.length === 0) return null;
  return (
    <details className="glossary" id="y-nghia-12-cung">
      <summary>
        <span className="glossary-title">Ý nghĩa 12 cung</span>
        <span className="glossary-sub">giải thích chung, ai cũng như nhau</span>
      </summary>
      <dl>
        {entries.map((g) => (
          <div key={g.key} className="glossary-row">
            <dt>
              {PALACE_LABELS[g.key]?.plain ?? g.title}{" "}
              <span className="topic-tech">(cung {PALACE_LABELS[g.key]?.technical ?? g.key})</span>
            </dt>
            <dd>{g.text}</dd>
          </div>
        ))}
      </dl>
    </details>
  );
}

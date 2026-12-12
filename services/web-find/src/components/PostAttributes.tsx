import type { AttributeRow } from "@/lib/posts";

/** Label/value rows (attributes, dates) as a description list. */
export function PostAttributes({ rows }: { rows: AttributeRow[] }) {
  if (!rows.length) return null;
  return <dl className="facts">
    {rows.map((row) => <div key={row.label}><dt>{row.label}</dt><dd>{row.value}</dd></div>)}
  </dl>;
}

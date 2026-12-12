import type { ReactNode } from "react";

export type Column<T> = {
  key: string;
  label: string;
  render: (row: T) => ReactNode;
  /** "end" right-aligns figures. */
  align?: "end";
};

/**
 * A plain captioned table. On a phone (CSS) each row stacks into a block and every cell shows its column label
 * (data-label), so nothing scrolls sideways.
 */
export function DataTable<T>({
  caption,
  columns,
  rows,
  rowKey,
  empty = "Chưa có dữ liệu",
  hideCaption = false,
}: {
  caption: string;
  columns: readonly Column<T>[];
  rows: readonly T[];
  rowKey: (row: T) => string;
  empty?: string;
  /** Keep the caption for screen readers only (the section heading already says it). */
  hideCaption?: boolean;
}) {
  if (rows.length === 0) return <p className="adm-empty">{empty}</p>;
  return (
    <table className="dtable">
      <caption className={hideCaption ? "sr-only" : "dtable-caption"}>{caption}</caption>
      <thead>
        <tr>
          {columns.map((c) => (
            <th key={c.key} scope="col" data-align={c.align}>
              {c.label}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={rowKey(r)}>
            {columns.map((c) => (
              <td key={c.key} data-label={c.label} data-align={c.align}>
                {c.render(r)}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

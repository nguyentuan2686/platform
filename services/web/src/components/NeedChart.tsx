import Link from "next/link";
import { Sage } from "@/components/Sage";

/**
 * A section that needs a saved chart, opened without one: the section's own page (its own H1),
 * asking for the birth details, never a silent redirect to another section.
 */
export function NeedChart({ title, why }: { title: string; why: string }) {
  return (
    <main className="ask-page need-chart">
      <Sage mood="greet" className="ask-sage" />
      <h1 className="h-display">{title}</h1>
      <p className="lead">Con lập lá số trước đã. {why}</p>
      <Link href="/vi" className="btn">
        Lập lá số
      </Link>
    </main>
  );
}

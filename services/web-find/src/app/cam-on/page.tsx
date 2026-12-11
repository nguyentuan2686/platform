import type { Metadata } from "next";

export const metadata: Metadata = { title: "Cảm ơn" };

export default function ThanksPage() {
  return <section className="panel prose"><h1>Cảm ơn</h1><p>Sắp có.</p></section>;
}

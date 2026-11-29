import { JsonLd } from "@/components/JsonLd";
import { HOME_FAQ } from "@/lib/homeFaq";
import { faqLd } from "@/lib/seo";

/** The home page FAQ: native disclosure items (no client JS) plus the matching FAQPage JSON-LD. */
export function HomeFaq() {
  return (
    <section className="home-faq" aria-labelledby="home-faq-title">
      <JsonLd data={faqLd(HOME_FAQ)} />
      <h2 id="home-faq-title">Hỏi đáp về xem tử vi online</h2>
      {HOME_FAQ.map((f) => (
        <details key={f.q}>
          <summary>{f.q}</summary>
          <p>{f.a}</p>
        </details>
      ))}
    </section>
  );
}

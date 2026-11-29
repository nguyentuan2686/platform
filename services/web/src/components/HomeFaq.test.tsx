import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { HomeFaq } from "@/components/HomeFaq";
import { HOME_FAQ } from "@/lib/homeFaq";

describe("HomeFaq", () => {
  it("shows every question and answer that the FAQPage JSON-LD declares", () => {
    const { container } = render(<HomeFaq />);
    expect(screen.getByRole("heading", { level: 2 }).textContent).toBe("Hỏi đáp về xem tử vi online");
    const ld = JSON.parse(container.querySelector('script[type="application/ld+json"]')?.textContent ?? "{}") as {
      mainEntity: { name: string; acceptedAnswer: { text: string } }[];
    };
    expect(ld.mainEntity).toHaveLength(HOME_FAQ.length);
    const summaries = [...container.querySelectorAll("summary")].map((s) => s.textContent);
    const answers = [...container.querySelectorAll("details p")].map((p) => p.textContent);
    expect(summaries).toEqual(ld.mainEntity.map((m) => m.name));
    expect(answers).toEqual(ld.mainEntity.map((m) => m.acceptedAnswer.text));
  });
});

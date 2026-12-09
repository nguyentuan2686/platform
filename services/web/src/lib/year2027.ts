/** Where "Xem năm 2027 của riêng con" lands for a saved chart: Hỏi thầy with a preset id, never free text in the URL. */
export const YEAR_ASK = "/vi/hoi?chu-de=VanNam&hoi=nam-2027";

/** The birth form opened from the 2027 pages: after saving, it lands on /vi/tu-vi-2027 (the own-year view). */
export const YEAR_FORM = "/vi?sau=tu-vi-2027";

/** Where the birth form may land after saving, by its `sau` field: a fixed map, never a URL from the caller. */
export const AFTER_BIRTH: Readonly<Record<string, string>> = { "tu-vi-2027": "/vi/tu-vi-2027" };

/** Question presets Hỏi thầy accepts from its URL. */
export const ASK_PRESETS: Record<string, string> = {
  "nam-2027": "Năm 2027 của tôi thế nào?",
};

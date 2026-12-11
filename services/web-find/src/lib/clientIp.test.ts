import { describe, expect, it } from "vitest";
import { clientIp } from "./clientIp";

const with_ = (value?: string) => new Headers(value === undefined ? {} : { "cf-connecting-ip": value });

describe("clientIp", () => {
  it("is the Cf-Connecting-IP header, trimmed", () => {
    expect(clientIp(with_(" 203.0.113.7 "))).toBe("203.0.113.7");
    expect(clientIp(with_("2001:db8:1:2::1"))).toBe("2001:db8:1:2::1");
  });

  it("is undefined when absent or not shaped like an IP literal", () => {
    expect(clientIp(with_())).toBeUndefined();
    for (const bad of ["", "localhost", "203.0.113.7, 198.51.100.1", "a".repeat(46), "1.2.3.4\nx"]) {
      let headers: Headers;
      try {
        headers = with_(bad);
      } catch {
        continue; // catch-ok: Headers refuses a newline itself, which is just as safe
      }
      expect(clientIp(headers)).toBeUndefined();
    }
  });
});

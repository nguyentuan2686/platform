import { afterEach, describe, expect, it, vi } from "vitest";
import { UpstreamError, UpstreamProblem, UpstreamValidation } from "./http";
import { notFound, seeOther } from "./responses";
import { BodyProblem, csrfRefusal, forwardResponse, problem, readJsonObject, readObject, reply, sseResponse, upstreamFailure } from "./route";

const ORIGIN = "http://localhost:3001";
const jsonReq = (body: string, type = "application/json") =>
  new Request(ORIGIN + "/api/x", { method: "POST", headers: { "content-type": type }, body });

afterEach(() => vi.restoreAllMocks());

describe("route helpers", () => {
  it("answers problems with the site's urn and never caches them", async () => {
    const res = problem(409, "no_profile");
    expect(res.status).toBe(409);
    expect(res.headers.get("content-type")).toBe("application/problem+json");
    expect(res.headers.get("cache-control")).toBe("private, no-store");
    expect(await res.json()).toEqual({ type: "urn:tuvi:no_profile", title: "no_profile", status: 409, reason: "no_profile" });
    expect(reply(400, { reason: "invalid" }).headers.get("cache-control")).toBe("no-store");
  });

  it("forwards status, body and content type only", async () => {
    const upstream = new Response('{"a":1}', {
      status: 409,
      headers: { "content-type": "application/problem+json", "set-cookie": "x=1", location: "http://evil.test/" },
    });
    const res = forwardResponse(upstream);
    expect(res.status).toBe(409);
    expect(await res.text()).toBe('{"a":1}');
    expect(res.headers.get("set-cookie")).toBeNull();
    expect(res.headers.get("location")).toBeNull();
    expect(res.headers.get("x-content-type-options")).toBe("nosniff");
    const sse = forwardResponse(new Response("data: x\n\n", { headers: { "content-type": "text/event-stream" } }));
    expect(sse.headers.get("x-accel-buffering")).toBe("no");
    expect(forwardResponse(new Response(null, { status: 204 })).status).toBe(204);
    expect(sseResponse(new Response("data: x\n\n")).headers.get("content-type")).toBe("text/event-stream; charset=utf-8");
  });

  it("reads a bounded JSON object body and refuses anything else with the right problem", async () => {
    expect(await readJsonObject(jsonReq('{"a":1}'))).toEqual({ a: 1 });
    const status = async (req: Request, max?: number) =>
      readJsonObject(req, max).then(
        () => 200,
        (e: unknown) => (e instanceof BodyProblem ? e.response.status : -1),
      );
    expect(await status(jsonReq('{"a":1}', "text/plain"))).toBe(415);
    expect(await status(jsonReq("[1]"))).toBe(400);
    expect(await status(jsonReq("{nope"))).toBe(400);
    expect(await status(jsonReq(JSON.stringify({ a: "x".repeat(100) })), 50)).toBe(413);
    expect(await readObject(jsonReq("{nope"))).toBeNull();
    expect(await readObject(jsonReq('{"q":"x"}'))).toEqual({ q: "x" });
  });

  it("guards state changes by origin", () => {
    expect(csrfRefusal(new Request(ORIGIN, { method: "POST", headers: { origin: ORIGIN } }))).toBeNull();
    expect(csrfRefusal(new Request(ORIGIN, { method: "POST", headers: { origin: "https://evil.test" } }))?.status).toBe(403);
  });

  it("maps an upstream failure to the browser's answer, logging the unexpected ones", async () => {
    const write = vi.spyOn(process.stdout, "write").mockReturnValue(true);
    expect(upstreamFailure(new UpstreamError(), "p").status).toBe(503);
    const conflict = upstreamFailure(new UpstreamProblem(409, "no_credits", "reading-tuvi"), "p");
    expect([conflict.status, await conflict.json()]).toEqual([409, { reason: "no_credits" }]);
    expect(write).not.toHaveBeenCalled();
    const denied = upstreamFailure(new UpstreamProblem(401, undefined, "reading-tuvi"), "p");
    expect([denied.status, await denied.json()]).toEqual([401, { reason: "unauthenticated" }]);
    const invalid = upstreamFailure(new UpstreamValidation({ question: "too long" }, "reading-tuvi"), "p");
    expect([invalid.status, await invalid.json()]).toEqual([400, { reason: "invalid", field: "question" }]);
    expect(write).toHaveBeenCalledTimes(2);
    expect(() => upstreamFailure(new TypeError("bug"), "p")).toThrow(TypeError);
  });

  it("redirects on the site's origin and answers a bare 404", () => {
    expect(seeOther("/vi/mua").headers.get("location")).toBe(ORIGIN + "/vi/mua");
    expect(seeOther("https://accounts.google.com/x").headers.get("location")).toBe("https://accounts.google.com/x");
    expect(seeOther("/vi").status).toBe(303);
    expect(notFound().status).toBe(404);
  });
});

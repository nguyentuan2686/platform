import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  loginGuest: vi.fn(),
  readSessionToken: vi.fn(),
  getViewer: vi.fn(),
  setSessionCookie: vi.fn(),
  bindLoginToSession: vi.fn(),
  takeLoginBinding: vi.fn(),
  rememberNext: vi.fn(),
  takeNext: vi.fn(),
  setOidcState: vi.fn(),
  takeOidcState: vi.fn(),
  facebookAuthorization: vi.fn(),
  facebookCallback: vi.fn(),
  startIdentityLink: vi.fn(),
  completeIdentityLink: vi.fn(),
  mergeGuest: vi.fn(),
}));

vi.mock("./session", () => ({
  loginGuest: (o: unknown) => m.loginGuest(o),
  readSessionToken: () => m.readSessionToken(),
  getViewer: () => m.getViewer(),
  setSessionCookie: (t: string, e: string) => m.setSessionCookie(t, e),
}));
vi.mock("./loginCookies", () => ({
  rememberNext: (n: unknown) => m.rememberNext(n),
  takeNext: () => m.takeNext(),
  setOidcState: (...a: unknown[]) => m.setOidcState(...a),
  takeOidcState: (...a: unknown[]) => m.takeOidcState(...a),
  bindLoginToSession: (s: string) => m.bindLoginToSession(s),
  takeLoginBinding: (s?: string) => m.takeLoginBinding(s),
}));
vi.mock("./identity", () => ({
  facebookAuthorization: (...a: unknown[]) => m.facebookAuthorization(...a),
  facebookCallback: (...a: unknown[]) => m.facebookCallback(...a),
  startIdentityLink: (...a: unknown[]) => m.startIdentityLink(...a),
  completeIdentityLink: (...a: unknown[]) => m.completeIdentityLink(...a),
}));
vi.mock("./qaMerge", () => ({ mergeGuest: (g: string, a: string) => m.mergeGuest(g, a) }));

import { UpstreamProblem } from "./http";
import { finishOAuth, isProvider, startLink, startLogin } from "./oauthLogin";
import { notFound } from "./responses";

// The app's route handlers are one-liners over these (services/web/src/app/api/auth/**, app/vi/dang-nhap/*/route.ts).
const startFacebook = (req: Request) => startLogin(req, "facebook");
const facebookBack = (req: Request) => finishOAuth(req, "facebook");
const googleBack = (req: Request) => finishOAuth(req, "google");
async function startLinkRoute(req: Request, ctx: { params: Promise<{ provider: string }> }): Promise<Response> {
  const { provider } = await ctx.params;
  return isProvider(provider) ? startLink(req, provider) : notFound();
}

const ORIGIN = "http://localhost:3001";
const STATE = "f".repeat(43);
const FB_URL = "https://www.facebook.com/v21.0/dialog/oauth?client_id=1&state=" + STATE;
const LOGIN = { session_token: "acc-session", account_id: "acc-1", expires_at: "2099-01-01T00:00:00Z", created: true };
const ACCOUNT = { kind: "account", accountId: "acc-1", token: "acc-token", emailMasked: "", isAdmin: false };

const post = (path: string, origin = ORIGIN) =>
  new Request(`${ORIGIN}${path}`, {
    method: "POST",
    headers: { origin, "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ next: "/vi/mua" }),
  });
const back = (path: string, qs: string) => new Request(`${ORIGIN}${path}?${qs}`);
const params = (provider: string) => ({ params: Promise.resolve({ provider }) });

let out: ReturnType<typeof vi.spyOn>;
beforeEach(() => {
  for (const f of Object.values(m)) f.mockReset();
  process.env.FACEBOOK_LOGIN = "1";
  process.env.GOOGLE_LOGIN = "1";
  m.loginGuest.mockResolvedValue({ guestId: "guest-1", token: "guest-token" });
  m.facebookAuthorization.mockResolvedValue({ authorization_url: FB_URL, state: STATE });
  m.facebookCallback.mockResolvedValue(LOGIN);
  m.startIdentityLink.mockResolvedValue({ authorization_url: FB_URL, state: STATE });
  m.completeIdentityLink.mockResolvedValue(undefined);
  m.mergeGuest.mockResolvedValue({ moved: 0 });
  m.takeNext.mockResolvedValue("/vi/mua");
  m.takeLoginBinding.mockResolvedValue(true);
  m.getViewer.mockResolvedValue(ACCOUNT);
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => {
  delete process.env.FACEBOOK_LOGIN;
  delete process.env.GOOGLE_LOGIN;
  out.mockRestore();
});

describe("Facebook login", () => {
  it("is 404 while FACEBOOK_LOGIN is off", async () => {
    delete process.env.FACEBOOK_LOGIN;
    expect((await startFacebook(post("/api/auth/facebook"))).status).toBe(404);
    expect((await facebookBack(back("/vi/dang-nhap/facebook", "code=c&state=s"))).status).toBe(404);
  });

  it("starts with the facebook redirect URI and a state cookie on the facebook callback path", async () => {
    const res = await startFacebook(post("/api/auth/facebook"));
    expect(res.status).toBe(303);
    expect(res.headers.get("location")).toBe(FB_URL);
    expect(m.facebookAuthorization).toHaveBeenCalledWith(`${ORIGIN}/vi/dang-nhap/facebook`, "guest-token");
    expect(m.setOidcState).toHaveBeenCalledWith(STATE, "/vi/dang-nhap/facebook");
    expect(m.bindLoginToSession).toHaveBeenCalledWith("guest-token");
  });

  it("refuses a foreign Origin", async () => {
    expect((await startFacebook(post("/api/auth/facebook", "https://evil.example"))).status).toBe(403);
  });

  it.each([
    ["another host", "https://evil.example/v21.0/dialog/oauth?state=" + STATE],
    ["the other provider's host", "https://accounts.google.com/o/oauth2/v2/auth?state=" + STATE],
    ["userinfo", "https://user:pw@www.facebook.com/v21.0/dialog/oauth?state=" + STATE],
  ])("refuses an authorization URL with %s, without logging the URL", async (_case, url) => {
    m.facebookAuthorization.mockResolvedValue({ authorization_url: url, state: STATE });
    const res = await startFacebook(post("/api/auth/facebook"));
    expect(res.headers.get("location")).toBe(`${ORIGIN}/vi/dang-nhap?loi=facebook`);
    expect(m.setOidcState).not.toHaveBeenCalled();
    expect(JSON.parse(String(out.mock.calls[0][0]))).toMatchObject({ level: "error", reason: "foreign_host" });
    expect(String(out.mock.calls[0][0])).not.toContain(new URL(url).host);
  });

  it("refuses a link whose authorization URL is on another host", async () => {
    m.startIdentityLink.mockResolvedValue({ authorization_url: "https://evil.example/x?state=" + STATE, state: STATE });
    const res = await startLinkRoute(post("/api/auth/link/facebook"), params("facebook"));
    expect(res.headers.get("location")).toBe(`${ORIGIN}/vi/tai-khoan?loi=lien-ket`);
    expect(m.setOidcState).not.toHaveBeenCalled();
  });

  it("the callback logs in, merges the guest and lands on next", async () => {
    m.takeOidcState.mockResolvedValue(STATE);
    const res = await facebookBack(back("/vi/dang-nhap/facebook", `code=cc&state=${STATE}`));
    expect(m.takeOidcState).toHaveBeenCalledWith("/vi/dang-nhap/facebook");
    expect(m.facebookCallback).toHaveBeenCalledWith("cc", STATE, "guest-token");
    expect(m.setSessionCookie).toHaveBeenCalledWith("acc-session", "2099-01-01T00:00:00Z");
    expect(res.headers.get("location")).toBe(`${ORIGIN}/vi/mua`);
  });

  it("a state mismatch or an upstream 401 goes back with ?loi=facebook", async () => {
    m.takeOidcState.mockResolvedValue(STATE);
    const mismatch = await facebookBack(back("/vi/dang-nhap/facebook", "code=c&state=other"));
    expect(mismatch.headers.get("location")).toBe(`${ORIGIN}/vi/dang-nhap?loi=facebook`);
    m.takeOidcState.mockResolvedValue(STATE);
    m.facebookCallback.mockRejectedValue(new UpstreamProblem(401, undefined, "identity-svc"));
    const stale = await facebookBack(back("/vi/dang-nhap/facebook", `code=c&state=${STATE}`));
    expect(stale.headers.get("location")).toBe(`${ORIGIN}/vi/dang-nhap?loi=facebook`);
    expect(out).not.toHaveBeenCalled();
  });
});

describe("linking from the account page", () => {
  it("starts a link for the account and marks the state cookie as a link", async () => {
    const res = await startLinkRoute(post("/api/auth/link/facebook"), params("facebook"));
    expect(res.headers.get("location")).toBe(FB_URL);
    expect(m.startIdentityLink).toHaveBeenCalledWith("facebook", "acc-token", `${ORIGIN}/vi/dang-nhap/facebook`);
    expect(m.setOidcState).toHaveBeenCalledWith(`link:${STATE}`, "/vi/dang-nhap/facebook");
  });

  it("an unknown provider is 404 and a guest is sent to login", async () => {
    expect((await startLinkRoute(post("/api/auth/link/github"), params("github"))).status).toBe(404);
    m.getViewer.mockResolvedValue({ kind: "guest", guestId: "g", token: "t" });
    const res = await startLinkRoute(post("/api/auth/link/google"), params("google"));
    expect(res.headers.get("location")).toBe(`${ORIGIN}/vi/dang-nhap?next=/vi/tai-khoan`);
  });

  it("a link state completes the link with the account session, never logs in", async () => {
    m.takeOidcState.mockResolvedValue(`link:${STATE}`);
    const res = await googleBack(back("/vi/dang-nhap/google", `code=cc&state=${STATE}`));
    expect(m.completeIdentityLink).toHaveBeenCalledWith("google", "acc-token", "cc", STATE);
    expect(m.setSessionCookie).not.toHaveBeenCalled();
    expect(res.headers.get("location")).toBe(`${ORIGIN}/vi/tai-khoan?lien-ket=google`);
  });

  it("an identity owned by another account or a missing session ends with an explained error", async () => {
    m.takeOidcState.mockResolvedValue(`link:${STATE}`);
    m.completeIdentityLink.mockRejectedValue(new UpstreamProblem(409, "identity_in_use", "identity-svc"));
    const inUse = await facebookBack(back("/vi/dang-nhap/facebook", `code=c&state=${STATE}`));
    expect(inUse.headers.get("location")).toBe(`${ORIGIN}/vi/tai-khoan?loi=lien-ket&ly-do=da-dung`);

    m.takeOidcState.mockResolvedValue(`link:${STATE}`);
    m.getViewer.mockResolvedValue({ kind: "anon" });
    const anon = await facebookBack(back("/vi/dang-nhap/facebook", `code=c&state=${STATE}`));
    expect(anon.headers.get("location")).toBe(`${ORIGIN}/vi/tai-khoan?loi=lien-ket`);

    m.takeOidcState.mockResolvedValue(`link:${STATE}`);
    const mismatch = await facebookBack(back("/vi/dang-nhap/facebook", "code=c&state=other"));
    expect(mismatch.headers.get("location")).toBe(`${ORIGIN}/vi/tai-khoan?loi=lien-ket`);
  });
});

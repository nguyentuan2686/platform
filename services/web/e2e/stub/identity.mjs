// identity-svc stub: guests, password accounts, /me, entitlements, the chart profile and its public share link, relatives, in memory.
// When STUB_INTERNAL_TOKEN is set, every service call must carry it in X-Internal-Token (else 401).
// Test control: GET /__last-reset-token → {token} (the link a real reset mail would carry).
// Test control: POST /__lock-relatives → every saved relative becomes locked (as after the first question about them).
import { randomBytes, randomUUID } from "node:crypto";
import { bump, series, vnToday, wave, windowOf } from "./adminData.mjs";

export const NAME = "identity-svc";
const GUEST_TTL_MS = 180 * 24 * 3600 * 1000;
const ACCOUNT_TTL_MS = 30 * 24 * 3600 * 1000;

/** token -> { kind: "guest", guest_id } | { kind: "account", account_id, username } */
const sessions = new Map();
/** subject id (guest_id or account_id) -> profile */
const profiles = new Map();
/** account_id -> saved relatives (at most 2, oldest first; birth stored as sent, the stub does not encrypt) */
const relatives = new Map();
/** subject id -> { share_id, created_at } (the active public link) */
const shares = new Map();
/** "user:<username>" -> { account_id, credits, pass, ledger } */
const accounts = new Map();

export function reset() {
  sessions.clear();
  profiles.clear();
  shares.clear();
  relatives.clear();
  accounts.clear();
  credentials.clear();
  displayNames.clear();
  resets.clear();
  lastResetToken = null;
  pageViewBatches.length = 0;
}

const findAccount = (accountId) => [...accounts.values()].find((a) => a.account_id === accountId);

const PASS_DAYS = {
  PASS_MONTH: ["MONTH", 30, 2],
  PASS_YEAR: ["YEAR", 365, null],
  FAMILY_MONTH: ["FAMILY_MONTH", 30, 6],
  FAMILY_YEAR: ["FAMILY_YEAR", 365, null],
};

/** A running family pass with questions left unlocks `family` (identity-svc Entitlements). */
function features(pass) {
  const running = pass && Date.parse(pass.ends_at) > Date.now() && (pass.questions_left === null || pass.questions_left > 0);
  return running && pass.kind.startsWith("FAMILY_") ? ["family"] : [];
}

/** payment-svc's PaymentSucceeded, applied in process (the payment stub calls it): credits or a pass. */
export function grant(accountId, productCode) {
  const acc = findAccount(accountId);
  if (!acc) return;
  const now = new Date();
  const credits = /^CREDIT_(\d+)$/.exec(productCode);
  if (credits) {
    const n = Number(credits[1]);
    acc.credits += n;
    acc.ledger.push({ delta: n, source: "CREDIT", reason: "purchase", topic: null, created_at: now.toISOString() });
    return;
  }
  const [kind, days, questions] = PASS_DAYS[productCode] ?? [];
  if (kind) acc.pass = { kind, ends_at: new Date(now.getTime() + days * 86400_000).toISOString(), questions_left: questions };
}

/** A refunded credit pack takes its credits back; false when some were already used. */
export function reverse(accountId, productCode) {
  const acc = findAccount(accountId);
  const n = Number(/^CREDIT_(\d+)$/.exec(productCode)?.[1] ?? 0);
  if (!acc || acc.credits < n) return false;
  acc.credits -= n;
  acc.ledger.push({ delta: -n, source: "CREDIT", reason: "reversal", topic: null, created_at: new Date().toISOString() });
  return true;
}

const problem = (status, extra = {}) => ({ type: "urn:problem:stub", title: "stub", status, trace_id: "", ...extra });
const newToken = () => randomBytes(32).toString("base64url");
const subjectId = (who) => (who.kind === "guest" ? who.guest_id : who.account_id);
function bearer(req) {
  const h = req.headers.authorization ?? "";
  return h.startsWith("Bearer ") ? h.slice(7) : undefined;
}

function validProfile(b) {
  return (
    b &&
    typeof b.label === "string" &&
    b.label.length >= 1 &&
    b.label.length <= 40 &&
    (b.calendar === "VN" || b.calendar === "CN") &&
    b.birth &&
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(b.birth.birth ?? "") &&
    (b.birth.gender === "male" || b.birth.gender === "female")
  );
}

/** The guest's profile and share link follow the user into the account (when it has none), as identity-svc does at login. */
function moveGuest(guestId, accountId) {
  const p = profiles.get(guestId);
  if (p && !profiles.has(accountId)) profiles.set(accountId, p);
  profiles.delete(guestId);
  const s = shares.get(guestId);
  if (s && !shares.has(accountId)) shares.set(accountId, s);
  shares.delete(guestId);
}

const MALE = ["con_trai", "chong", "bo", "anh", "em_trai"];
const FEMALE = ["con_gai", "vo", "me", "chi", "em_gai"];
const EITHER = ["chau", "khac"];


/** GET/POST /me/relatives, GET/PUT/DELETE /me/relatives/{id}: account-only, at most 2, locked after a question. */
function relativesRoute(route, who, body, res, send) {
  const fail = (status, extra) => send(res, status, problem(status, extra), "application/problem+json");
  if (who.kind !== "account") return fail(404, { reason: "not_found" });
  const list = relatives.get(who.account_id) ?? [];
  relatives.set(who.account_id, list);
  const [method, path] = route.split(" ");
  const id = path.slice("/me/relatives/".length);
  if (path === "/me/relatives") {
    if (method === "GET") return send(res, 200, list);
    if (method !== "POST") return fail(405);
  }
  const old = path === "/me/relatives" ? undefined : list.find((r) => r.id === id);
  if (path !== "/me/relatives" && !old) return fail(404, { reason: "not_found" });
  if (method === "GET") return send(res, 200, old);
  if (method === "DELETE") {
    if (old.locked) return fail(409, { reason: "relative_locked" });
    list.splice(list.indexOf(old), 1);
    return send(res, 204);
  }
  const relation = body?.relation;
  if (!validProfile(body) || ![...MALE, ...FEMALE, ...EITHER].includes(relation)) {
    return fail(400, { errors: [{ field: "birth", message: "invalid" }] });
  }
  const gender = body.birth.gender;
  if ((MALE.includes(relation) && gender !== "male") || (FEMALE.includes(relation) && gender !== "female")) {
    return fail(400, { errors: [{ field: "relation", message: "relation_gender_mismatch" }] });
  }
  const birth = { zone: "Asia/Ho_Chi_Minh", ...body.birth };
  if (old?.locked && JSON.stringify(old.birth) !== JSON.stringify(birth)) return fail(409, { reason: "profile_locked" });
  if (old?.locked && old.relation !== relation) return fail(409, { reason: "relative_locked" });
  if (!old && list.length >= 2) return fail(409, { reason: "relatives_full" });
  const r = { id: old?.id ?? randomUUID(), relation, label: body.label, birth, calendar: body.calendar, locked: old?.locked ?? false };
  if (old) list[list.indexOf(old)] = r;
  else list.push(r);
  send(res, old ? 200 : 201, r);
}

/** username -> { password, account_id } (same signup bonus as identity-svc). */
const credentials = new Map();
const RECOVERY = "ABCDE-FGHJK-MNPQR-STVWX";
/** The code issued after a recovery (identity-svc rotates the code on every use). */
const RECOVERY_NEXT = "ZYXWV-TSRQP-NMKJH-GFEDC";
/** account_id -> Họ tên (PUT /me/display-name; GET /me returns it as display_name). */
const displayNames = new Map();
/** reset-link token -> username (POST /auth/password/reset-requests; test control GET /__last-reset-token). */
const resets = new Map();
let lastResetToken = null;
const codeKey = (c) => String(c ?? "").toUpperCase().replace(/[^0-9A-Z]/g, "");

function newAccount(key) {
  const account = {
    account_id: randomUUID(),
    credits: 1,
    pass: null,
    ledger: [{ delta: 1, source: "CREDIT", reason: "signup_bonus", topic: null, created_at: new Date().toISOString() }],
  };
  accounts.set(key, account);
  return account;
}

/** Sign-up (409 username_taken, 400 on rule breaks) or login (401 for any mismatch), like identity-svc. */
function passwordAuth(signup, req, res, body, send) {
  const username = typeof body?.username === "string" ? body.username.trim().toLowerCase() : "";
  const password = typeof body?.password === "string" ? body.password : "";
  let cred = credentials.get(username);
  if (signup) {
    if (!/^[a-z0-9](?:[a-z0-9._-]{1,28})[a-z0-9]$/.test(username)) {
      send(res, 400, problem(400, { errors: [{ field: "username", message: "invalid" }] }), "application/problem+json");
      return;
    }
    if (password.length < 10) {
      send(res, 400, problem(400, { errors: [{ field: "password", message: "invalid" }] }), "application/problem+json");
      return;
    }
    if (cred) {
      send(res, 409, problem(409, { reason: "username_taken" }), "application/problem+json");
      return;
    }
    const email = typeof body?.email === "string" && body.email.includes("@") ? body.email.trim().toLowerCase() : null;
    cred = { password, code: RECOVERY, email, account_id: newAccount(`user:${username}`).account_id };
    credentials.set(username, cred);
  } else if (!cred || cred.password !== password) {
    send(res, 401, problem(401), "application/problem+json");
    return;
  }
  const guestToken = bearer(req);
  const guest = sessions.get(guestToken ?? "");
  if (guest?.kind === "guest") {
    moveGuest(guest.guest_id, cred.account_id);
    sessions.delete(guestToken);
  }
  const token = newToken();
  sessions.set(token, { kind: "account", account_id: cred.account_id, username });
  send(res, signup ? 201 : 200, {
    session_token: token,
    account_id: cred.account_id,
    expires_at: new Date(Date.now() + ACCOUNT_TTL_MS).toISOString(),
    created: signup,
    ...(signup ? { recovery_code: RECOVERY, email_verification: "none" } : {}),
  });
}

/** "Quên mật khẩu" with the recovery code: a new password, a new session and a rotated code (401 for any mismatch). */
function passwordRecover(req, res, body, send) {
  const username = typeof body?.username === "string" ? body.username.trim().toLowerCase() : "";
  const cred = credentials.get(username);
  const password = typeof body?.new_password === "string" ? body.new_password : "";
  if (!cred || codeKey(cred.code) !== codeKey(body?.recovery_code)) {
    send(res, 401, problem(401), "application/problem+json");
    return;
  }
  if (password.length < 10) {
    send(res, 400, problem(400, { errors: [{ field: "new_password", message: "invalid" }] }), "application/problem+json");
    return;
  }
  cred.password = password;
  cred.code = RECOVERY_NEXT;
  const token = newToken();
  sessions.set(token, { kind: "account", account_id: cred.account_id, username });
  send(res, 200, {
    session_token: token,
    account_id: cred.account_id,
    expires_at: new Date(Date.now() + ACCOUNT_TTL_MS).toISOString(),
    created: false,
    recovery_code: cred.code,
  });
}

export function handle(req, res, body, send) {
  const route = `${req.method} ${(req.url ?? "").split("?")[0]}`;
  if (route === "GET /__last-reset-token") {
    send(res, 200, { token: lastResetToken });
    return true;
  }
  if (route === "GET /__page-views") {
    send(res, 200, pageViewBatches);
    return true;
  }
  if (route === "POST /__lock-relatives") {
    // as the first question about a relative does (identity sets birth_locked_at on the first consume)
    for (const list of relatives.values()) for (const r of list) r.locked = true;
    send(res, 204);
    return true;
  }
  const want = process.env.STUB_INTERNAL_TOKEN;
  if (want && req.headers["x-internal-token"] !== want) {
    send(res, 401, problem(401), "application/problem+json");
    return true;
  }
  if (route === "POST /internal/page-views") {
    pageViews(res, body, send);
    return true;
  }
  if (route.startsWith("GET /admin/")) {
    if (req.headers["x-admin-token"] !== process.env.STUB_ADMIN_TOKEN) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    adminApi(req, res, send);
    return true;
  }
  if (req.method === "GET" && route.startsWith("GET /shares/")) {
    // Service-to-service: the FULL birth, like identity-svc (the web must reduce it).
    const id = route.slice("GET /shares/".length);
    const owner = [...shares.entries()].find(([, s]) => s.share_id === id)?.[0];
    const p = owner ? profiles.get(owner) : undefined;
    if (p) send(res, 200, { birth: p.birth, calendar: p.calendar });
    else send(res, 404, problem(404), "application/problem+json");
    return true;
  }
  if (route === "POST /guests") {
    const token = newToken();
    const guest_id = randomUUID();
    sessions.set(token, { kind: "guest", guest_id });
    send(res, 201, { session_token: token, guest_id, expires_at: new Date(Date.now() + GUEST_TTL_MS).toISOString() });
    return true;
  }
  if (route === "POST /auth/password/signup" || route === "POST /auth/password/login") {
    passwordAuth(route.endsWith("signup"), req, res, body, send);
    return true;
  }
  if (route === "POST /auth/password/reset-requests") {
    // 202 whatever the login; a link only for an account with an email (identity-svc also wants it verified).
    const login = typeof body?.login === "string" ? body.login.trim().toLowerCase() : "";
    const found = [...credentials.entries()].find(([u, c]) => u === login || (c.email && c.email === login));
    if (found?.[1].email) {
      lastResetToken = newToken();
      resets.set(lastResetToken, found[0]);
    }
    send(res, 202, { status: "sent_if_allowed" });
    return true;
  }
  if (route === "POST /auth/password/resets") {
    const username = typeof body?.token === "string" ? resets.get(body.token) : undefined;
    const cred = username ? credentials.get(username) : undefined;
    if (!cred) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    resets.delete(body.token);
    cred.password = String(body?.new_password ?? "");
    const token = newToken();
    sessions.set(token, { kind: "account", account_id: cred.account_id, username });
    send(res, 200, { session_token: token, account_id: cred.account_id, expires_at: new Date(Date.now() + ACCOUNT_TTL_MS).toISOString(), created: false });
    return true;
  }
  if (route === "POST /auth/password/recover") {
    passwordRecover(req, res, body, send);
    return true;
  }
  if (route.startsWith("GET /auth/google/") || route === "POST /auth/google/callback") {
    send(res, 503, problem(503), "application/problem+json"); // Google login not configured
    return true;
  }
  if (!route.includes(" /me") && route !== "DELETE /sessions/current") return false;

  const token = bearer(req);
  const who = token ? sessions.get(token) : undefined;
  if (!who) {
    send(res, 401, problem(401), "application/problem+json");
    return true;
  }
  const sid = subjectId(who);
  if (route.includes(" /me/relatives")) {
    relativesRoute(route, who, body, res, send);
    return true;
  }
  switch (route) {
    case "DELETE /sessions/current":
      sessions.delete(token);
      send(res, 204);
      return true;
    case "GET /me":
      send(res, 200, { ...who, display_name: who.kind === "account" ? displayNames.get(who.account_id) : undefined });
      return true;
    case "PUT /me/display-name": {
      if (who.kind !== "account") {
        send(res, 403, problem(403), "application/problem+json");
        return true;
      }
      const name = typeof body?.display_name === "string" ? body.display_name.trim() : "";
      if (name) displayNames.set(who.account_id, name);
      else displayNames.delete(who.account_id);
      send(res, 204);
      return true;
    }
    case "POST /me/password": {
      const cred = who.kind === "account" && who.username ? credentials.get(who.username) : undefined;
      if (!cred) {
        send(res, 409, problem(409, { reason: "no_credential" }), "application/problem+json");
        return true;
      }
      if (body?.current_password !== cred.password) {
        send(res, 400, problem(400, { errors: [{ field: "current_password", message: "incorrect" }] }), "application/problem+json");
        return true;
      }
      cred.password = String(body?.new_password ?? "");
      send(res, 204);
      return true;
    }
    case "GET /me/profile": {
      const p = profiles.get(sid);
      if (p) send(res, 200, p);
      else send(res, 404, problem(404), "application/problem+json");
      return true;
    }
    case "PUT /me/profile": {
      if (!validProfile(body)) {
        send(res, 400, problem(400, { errors: [{ field: "birth", message: "invalid" }] }), "application/problem+json");
        return true;
      }
      const old = profiles.get(sid);
      const birth = { zone: "Asia/Ho_Chi_Minh", ...body.birth };
      if (old?.locked && JSON.stringify(old.birth) !== JSON.stringify(birth)) {
        send(res, 409, problem(409, { reason: "profile_locked" }), "application/problem+json");
        return true;
      }
      const p = { id: old?.id ?? randomUUID(), label: body.label, birth, calendar: body.calendar, locked: old?.locked ?? false };
      profiles.set(sid, p);
      send(res, 200, p);
      return true;
    }
    case "DELETE /me/profile":
      profiles.delete(sid);
      shares.delete(sid);
      send(res, 204);
      return true;
    case "PUT /me/profile/share": {
      if (!profiles.has(sid)) {
        send(res, 409, problem(409, { reason: "no_profile" }), "application/problem+json");
        return true;
      }
      if (!shares.has(sid)) shares.set(sid, { share_id: randomBytes(16).toString("base64url"), created_at: new Date().toISOString() });
      send(res, 200, shares.get(sid));
      return true;
    }
    case "GET /me/profile/share":
      if (shares.has(sid)) send(res, 200, shares.get(sid));
      else send(res, 404, problem(404), "application/problem+json");
      return true;
    case "DELETE /me/profile/share":
      shares.delete(sid);
      send(res, 204);
      return true;
    case "GET /me/entitlements": {
      if (who.kind !== "account") {
        send(res, 403, problem(403), "application/problem+json");
        return true;
      }
      const acc = [...accounts.values()].find((a) => a.account_id === who.account_id);
      // like ADMIN_USERNAMES of identity-svc: a login name starting "admin." is an admin account
      const admin = typeof who.username === "string" && who.username.startsWith("admin.");
      send(res, 200, { credits: acc?.credits ?? 0, pass: acc?.pass ?? null, features: features(acc?.pass), ...(admin ? { admin: true } : {}) });
      return true;
    }
    case "GET /me/login-methods": {
      if (who.kind !== "account") {
        send(res, 403, problem(403), "application/problem+json");
        return true;
      }
      const username = who.username;
      send(res, 200, {
        ...(username ? { username } : {}),
        has_password: Boolean(username),
        ...(who.email_masked ? { email_masked: who.email_masked } : {}),
        identities: [],
        has_recovery_code: Boolean(username),
      });
      return true;
    }
    case "GET /me/ledger": {
      const acc = who.kind === "account" ? findAccount(who.account_id) : undefined;
      if (!acc) send(res, 403, problem(403), "application/problem+json");
      else send(res, 200, [...acc.ledger].reverse()); // newest first
      return true;
    }
    default:
      return false;
  }
}

// --- Helpers for the reading-tuvi stub (in-process stand-ins for its identity-svc calls). ---

/** The subject behind a session token: { id, kind: "guest" | "account" }, or null. */
export function subjectOf(token) {
  const who = token ? sessions.get(token) : undefined;
  return who ? { id: subjectId(who), kind: who.kind } : null;
}

/** Whether the subject (guest or account id) has saved a chart. */
export function hasProfile(id) {
  return profiles.has(id);
}

/**
 * reading-tuvi consuming one question of the account behind `token`: a running pass with questions left first
 * (as identity-svc), else a credit; false when it has neither.
 */
export function consume(token) {
  const who = token ? sessions.get(token) : undefined;
  const acc = who?.kind === "account" ? findAccount(who.account_id) : undefined;
  const pass = acc?.pass;
  if (pass && Date.parse(pass.ends_at) > Date.now() && (pass.questions_left === null || pass.questions_left > 0)) {
    if (pass.questions_left !== null) pass.questions_left -= 1;
    return true;
  }
  if (!acc || acc.credits < 1) return false;
  acc.credits -= 1;
  acc.ledger.push({ delta: -1, source: "CREDIT", reason: "consume", topic: null, created_at: new Date().toISOString() });
  return true;
}

/** The saved relatives of the account behind `token` ([] for a guest), as reading-tuvi reads them (GET /me/relatives). */
export function relativesOf(token) {
  const who = token ? sessions.get(token) : undefined;
  return who?.kind === "account" ? (relatives.get(who.account_id) ?? []) : [];
}

/** Whether the account behind `token` has the `family` feature (a running family pass with questions). */
export function hasFamily(token) {
  const who = token ? sessions.get(token) : undefined;
  const acc = who?.kind === "account" ? findAccount(who.account_id) : undefined;
  return features(acc?.pass).includes("family");
}

/**
 * reading-tuvi consuming one question about relative `relativeId`: only a family pass pays (identity-svc
 * consume with relative_id, else 409 family_pass_required); the first one locks the relative's birth.
 */
export function consumeFamily(token, relativeId) {
  if (!hasFamily(token)) return false;
  const who = sessions.get(token);
  const acc = findAccount(who.account_id);
  if (acc.pass.questions_left !== null) acc.pass.questions_left -= 1;
  const r = relativesOf(token).find((x) => x.id === relativeId);
  if (r) r.locked = true;
  return true;
}

// --- Admin console (GET /admin/*: internal + admin token) and page-view counting (POST /internal/page-views). ---
// Test control: GET /__page-views → every batch web flushed since the last reset.

/** Batches web flushed to POST /internal/page-views (recorder for the e2e). */
const pageViewBatches = [];
const DEVICES = ["mobile", "tablet", "desktop"];

function pageViews(res, body, send) {
  const views = Array.isArray(body?.views) ? body.views : null;
  const visitors = Array.isArray(body?.visitors) ? body.visitors : null;
  const ok =
    body?.site === "tuvi" &&
    views &&
    visitors &&
    views.length <= 500 &&
    visitors.length <= 5000 &&
    views.every((v) => /^\d{4}-\d{2}-\d{2}$/.test(v.day) && /^\/.{0,199}$/.test(v.path) && String(v.referrer).length <= 60 && DEVICES.includes(v.device) && v.count >= 1) &&
    visitors.every((v) => /^\d{4}-\d{2}-\d{2}$/.test(v.day) && /^[0-9a-f]{64}$/.test(v.hash));
  if (!ok) {
    send(res, 400, problem(400, { errors: [{ field: "views", message: "invalid" }] }), "application/problem+json");
    return;
  }
  pageViewBatches.push({ views, visitors });
  send(res, 204);
}

/** Demo accounts shown next to the ones the test signs up (fake names, example.com). */
const DEMO_ACCOUNTS = [
  ["Nguyễn Minh Anh", "minhanh", "minhanh@example.com", ["google"], 3, 2],
  ["Trần Thu Hà", null, "thuha@example.com", ["google", "password"], 0, 5],
  [null, "hoang.long", null, ["password"], 4, 9],
  ["Lê Quốc Bảo", null, "quocbao@example.com", ["facebook"], 1, 14],
  ["Phạm Ngọc Lan", "ngoclan", "ngoclan@example.com", ["password"], 7, 21],
  [null, null, "khach.vip@example.com", [], 0, 27],
].map(([display_name, username, email, methods, balance, daysAgo], i) => ({
  id: `00000000-0000-4000-8000-00000000000${i + 1}`,
  email,
  username,
  display_name,
  methods,
  daysAgo,
  balance,
}));

function accountRows() {
  const now = Date.now();
  const live = [...credentials.entries()].map(([username, c]) => {
    const acc = findAccount(c.account_id);
    return {
      id: c.account_id,
      email: c.email ?? null,
      username,
      display_name: displayNames.get(c.account_id) ?? null,
      methods: ["password"],
      created_at: acc?.ledger[0]?.created_at ?? new Date(now).toISOString(),
      last_sign_in_at: new Date(now).toISOString(),
      balance: acc?.credits ?? 0,
    };
  });
  const demo = DEMO_ACCOUNTS.map(({ daysAgo, ...a }) => ({
    ...a,
    created_at: new Date(now - daysAgo * 86400_000 - 3600_000).toISOString(),
    last_sign_in_at: new Date(now - Math.floor(daysAgo / 2) * 86400_000 - 1800_000).toISOString(),
  }));
  return [...live.reverse(), ...demo];
}

function identityStats() {
  const accounts = series(wave(5, 0.25, 2.5, 1));
  const guests = series(wave(60, 2, 18, 3));
  const signIns = series(wave(22, 0.5, 7, 5));
  const live = credentials.size;
  return {
    accounts: bump(windowOf(accounts, { total: 1284, prev_d7: 41, prev_d30: 158 }), live),
    guests: windowOf(guests, { total: 21876, prev_d7: 420, prev_d30: 1806 }),
    sign_ins: windowOf(signIns, { total: 9411, prev_d7: 160, prev_d30: 702 }),
    accounts_by_method: { google: 612, facebook: 133, password: 571 + live, email_only: 48 },
    credits: {
      granted: windowOf(series(wave(14, 0.3, 6, 2)), { total: 8240, prev_d7: 90, prev_d30: 380 }),
      consumed: windowOf(series(wave(11, 0.3, 5, 4)), { total: 7012, prev_d7: 70, prev_d30: 301 }),
      outstanding: 1228,
      active_passes: 37,
    },
    admin_questions: windowOf(series(() => 0), { total: 12, prev_d7: 0, prev_d30: 2 }),
    shares: windowOf(series(wave(3, 0.05, 2, 6)), { total: 640, prev_d7: 19, prev_d30: 77 }),
    saved_profiles: 3317,
    series: { accounts, guests, sign_ins: signIns },
  };
}

function trafficStats() {
  const views = series(wave(420, 6, 90, 2));
  const visitors = series(wave(150, 2.5, 35, 2));
  // what web flushed during the test counts too
  const today = vnToday();
  const flushed = pageViewBatches.flatMap((b) => b.views);
  const liveToday = flushed.filter((v) => v.day === today).reduce((s, v) => s + v.count, 0);
  const liveVisitors = new Set(pageViewBatches.flatMap((b) => b.visitors).filter((v) => v.day === today).map((v) => v.hash)).size;
  views[29].value += liveToday;
  visitors[29].value += liveVisitors;
  const pages = new Map([
    ["/vi", 6120],
    ["/vi/la-so", 3904],
    ["/vi/tu-vi-2027", 2210],
    ["/vi/hoi", 1702],
    ["/vi/xem-so/sim", 1150],
    ["/vi/kien-thuc/sao/tu-vi", 640],
    ["/vi/hom-nay", 612],
    ["/vi/chia-se/[id]", 388],
    ["/vi/mua", 301],
    ["/(khac)", 97],
  ]);
  const sources = new Map([
    ["google", 7420],
    ["(truc tiep)", 4102],
    ["facebook", 2390],
    ["zalo", 1810],
    ["(noi bo)", 1220],
    ["tiktok", 402],
    ["coccoc.com", 96],
  ]);
  const devices = { mobile: 13212, tablet: 488, desktop: 3540 };
  for (const v of flushed) {
    pages.set(v.path, (pages.get(v.path) ?? 0) + v.count);
    sources.set(v.referrer, (sources.get(v.referrer) ?? 0) + v.count);
    devices[v.device] += v.count;
  }
  const top = (m, key) =>
    [...m.entries()]
      .sort((a, b) => b[1] - a[1])
      .slice(0, 15)
      .map(([k, n]) => ({ [key]: k, views: n }));
  const { total: _t, ...visitorWindow } = windowOf(visitors, { total: 0, prev_d7: 980, prev_d30: 3900 });
  void _t;
  return {
    views: windowOf(views, { total: 412_380, prev_d7: 2700, prev_d30: 11_020 }),
    visitors: visitorWindow,
    series: { views, visitors },
    top_pages_d30: top(pages, "path"),
    referrers_d30: top(sources, "referrer"),
    devices_d30: devices,
  };
}

function adminApi(req, res, send) {
  const url = new URL(req.url ?? "/", "http://stub");
  if (url.searchParams.get("site") && url.searchParams.get("site") !== "tuvi") {
    send(res, 400, problem(400, { errors: [{ field: "site", message: "invalid" }] }), "application/problem+json");
    return;
  }
  if (url.pathname === "/admin/stats") return send(res, 200, identityStats());
  if (url.pathname === "/admin/traffic") return send(res, 200, trafficStats());
  if (url.pathname === "/admin/accounts") {
    const q = (url.searchParams.get("q") ?? "").trim().toLowerCase();
    const page = Math.max(1, Number(url.searchParams.get("page") ?? 1) || 1);
    const all = accountRows().filter(
      (a) => !q || a.id === q || [a.email, a.username, a.display_name].some((v) => v && v.toLowerCase().includes(q)),
    );
    return send(res, 200, { items: all.slice((page - 1) * 20, page * 20), page, has_more: all.length > page * 20 });
  }
  const one = /^\/admin\/accounts\/([^/]+)$/.exec(url.pathname);
  const a = one ? accountRows().find((x) => x.id === decodeURIComponent(one[1])) : undefined;
  if (!a) return send(res, 404, problem(404), "application/problem+json");
  const live = findAccount(a.id);
  const ledger = live
    ? [...live.ledger].reverse()
    : [
        { delta: -1, source: "CREDIT", reason: "consume", topic: "SuNghiep", created_at: new Date(Date.now() - 2 * 86400_000).toISOString() },
        { delta: 5, source: "CREDIT", reason: "purchase", topic: null, created_at: new Date(Date.now() - 3 * 86400_000).toISOString() },
        { delta: 1, source: "CREDIT", reason: "signup_bonus", topic: null, created_at: a.created_at },
      ];
  const passes = live?.pass
    ? [{ kind: live.pass.kind, starts_at: new Date().toISOString(), ends_at: live.pass.ends_at, questions_included: live.pass.questions_left }]
    : [];
  send(res, 200, { ...a, ledger, passes, profiles: profiles.has(a.id) ? 1 : 0, shares: shares.has(a.id) ? 1 : 0 });
}

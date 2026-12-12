#!/usr/bin/env bash
# Usage: scripts/smoke-identity-payment.sh [IDENTITY_URL] [PAYMENT_URL] [MAILPIT_URL] [WEB_URL]   (curl + sed only)
# Needs identity-svc, payment-svc, Mailpit, Postgres and Redpanda (local compose, --profile app).
# Flow: guest -> magic link (mail read from Mailpit) -> login (1 signup credit) -> CREDIT_5 order
#       -> simulated SePay transfer -> credits 6 -> duplicate delivery -> credits still 6
#       -> FAMILY_MONTH order paid the same way -> entitlements show "family" -> one saved relative.
# The astrology run reuses the same email and username and checks that the two accounts and wallets are separate.
# With WEB_URL (web with DEV_PAYMENT_SIMULATOR=1, e.g. k8s-e2e): a second CREDIT_5 order is paid through web's dev
# simulator (POST /api/dev/sepay as the logged-in viewer) -> credits 11. That proves web signs with the same
# SEPAY_WEBHOOK_SECRET as payment-svc (a mismatch is a 401 upstream, answered 503).
set -euo pipefail
IDENTITY="${1:-http://localhost:8084}"
PAYMENT="${2:-http://localhost:8085}"
MAILPIT="${3:-http://localhost:8025}"
WEB="${4:-}"
TOKEN="${INTERNAL_API_TOKEN:-local-test-internal-token}"
HERE="$(cd "$(dirname "$0")" && pwd)"
fail() { echo "FAIL: $*" >&2; exit 1; }

# call METHOD URL [BODY [BEARER [SITE]]] -> sets STATUS and JSON (single line)
call() {
  local args=(-sS -w '\n%{http_code}' -X "$1" "$2" -H "X-Internal-Token: $TOKEN")
  [ -n "${3:-}" ] && args+=(-H 'Content-Type: application/json' -d "$3")
  [ -n "${4:-}" ] && args+=(-H "Authorization: Bearer $4")
  [ -n "${5:-}" ] && args+=(-H "X-Site: $5")
  local resp
  resp=$(curl "${args[@]}") || fail "$1 $2 unreachable"
  STATUS=$(printf '%s' "$resp" | tail -n1)
  JSON=$(printf '%s' "$resp" | sed '$d' | tr -d '\r\n')
}
field() { printf '%s' "$JSON" | sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"; }
credits() {
  call GET "$IDENTITY/me/entitlements" "" "${1:-$SESSION}" "${2:-}"
  [ "$STATUS" = "200" ] || fail "GET /me/entitlements expected 200, got $STATUS"
  printf '%s' "$JSON" | sed -n 's/.*"credits":\([0-9]*\).*/\1/p'
}

EMAIL="smoke+$(date +%s)@example.test"

call POST "$IDENTITY/guests"
[ "$STATUS" = "201" ] || fail "POST /guests expected 201, got $STATUS"
GUEST=$(field session_token)
[ -n "$GUEST" ] || fail "no guest session_token"

# Start from an empty mailbox so a stale message can never be picked.
curl -sS -X DELETE "$MAILPIT/api/v1/messages" >/dev/null || fail "Mailpit unreachable"
call POST "$IDENTITY/auth/magic-links" "{\"email\":\"$EMAIL\",\"lang\":\"vi\"}" "$GUEST"
[ "$STATUS" = "202" ] || fail "POST /auth/magic-links expected 202, got $STATUS"

# Newest message in Mailpit (the API lists newest first); wait up to 10 s for delivery.
MSG_ID=""
for _ in $(seq 1 20); do
  LIST=$(curl -sS "$MAILPIT/api/v1/messages?limit=1" | tr -d '\r\n') || fail "Mailpit unreachable"
  MSG_ID=$(printf '%s' "$LIST" | sed -n 's/.*"messages":\[{"ID":"\([^"]*\)".*/\1/p')
  [ -n "$MSG_ID" ] && break
  sleep 0.5
done
[ -n "$MSG_ID" ] || fail "no mail arrived in Mailpit"
MAIL=$(curl -sS "$MAILPIT/api/v1/message/$MSG_ID" | tr -d '\r\n')
grep -qF "$EMAIL" <<<"$MAIL" || fail "newest mail is not addressed to this run"
LINK_TOKEN=$(printf '%s' "$MAIL" | sed -n 's/.*xac-nhan?token=\([A-Za-z0-9_-]*\).*/\1/p')
[ -n "$LINK_TOKEN" ] || fail "no token in the newest mail"

call POST "$IDENTITY/auth/magic-links/verify" "{\"token\":\"$LINK_TOKEN\"}" "$GUEST"
[ "$STATUS" = "200" ] || fail "verify expected 200, got $STATUS"
SESSION=$(field session_token)
ACCOUNT=$(field account_id)
[ -n "$SESSION" ] && [ -n "$ACCOUNT" ] || fail "verify returned no session/account"

C=$(credits)
[ "$C" = "1" ] || fail "expected 1 signup credit, got '$C'"

call POST "$PAYMENT/orders" "{\"account_id\":\"$ACCOUNT\",\"site\":\"tuvi\",\"product_code\":\"CREDIT_5\",\"currency\":\"VND\",\"provider\":\"SEPAY\",\"adult_confirmed\":true}"
[ "$STATUS" = "201" ] || fail "POST /orders expected 201, got $STATUS: $JSON"
CODE=$(field code)
[ -n "$CODE" ] || fail "order has no code"

TX="$(date +%s)$$"
OUT=$("$HERE/sepay-simulate.sh" "$PAYMENT" "$CODE" 119000 "$TX") || fail "sepay-simulate failed: $OUT"
grep -q 'HTTP 200' <<<"$OUT" || fail "webhook not accepted: $OUT"

C=""
for _ in $(seq 1 30); do
  C=$(credits)
  [ "$C" = "6" ] && break
  sleep 0.5
done
[ "$C" = "6" ] || fail "expected 6 credits within 15 s, got '$C'"

# The same bank transaction delivered again must change nothing.
OUT=$("$HERE/sepay-simulate.sh" "$PAYMENT" "$CODE" 119000 "$TX") || fail "duplicate webhook failed: $OUT"
grep -q 'HTTP 200' <<<"$OUT" || fail "duplicate webhook not accepted: $OUT"
sleep 3
C=$(credits)
[ "$C" = "6" ] || fail "duplicate delivery changed credits to '$C'"


if [ -n "$WEB" ]; then
  call POST "$PAYMENT/orders" "{\"account_id\":\"$ACCOUNT\",\"site\":\"tuvi\",\"product_code\":\"CREDIT_5\",\"currency\":\"VND\",\"provider\":\"SEPAY\",\"adult_confirmed\":true}"
  [ "$STATUS" = "201" ] || fail "POST /orders (simulator) expected 201, got $STATUS: $JSON"
  SIM_ORDER=$(field order_id)
  [ -n "$SIM_ORDER" ] || fail "simulator order has no order_id"
  # The web session cookie holds the identity session token (COOKIE_SECURE=0: tv_sid); Origin must be WEB_ORIGIN.
  SIM_STATUS=$(curl -sS -o /dev/null -w '%{http_code}' -X POST "$WEB/api/dev/sepay" \
    -H "Origin: $WEB" -H "Cookie: tv_sid=$SESSION" -H 'Content-Type: application/json' \
    -d "{\"order_id\":\"$SIM_ORDER\"}") || fail "web $WEB unreachable"
  [ "$SIM_STATUS" = "204" ] || fail "POST $WEB/api/dev/sepay expected 204, got $SIM_STATUS (503 = web and payment-svc disagree on SEPAY_WEBHOOK_SECRET)"
  for _ in $(seq 1 30); do
    C=$(credits)
    [ "$C" = "11" ] && break
    sleep 0.5
  done
  [ "$C" = "11" ] || fail "expected 11 credits within 15 s after the web simulator transfer, got '$C'"
  echo "OK web-dev-simulator order=$SIM_ORDER credits=$C"
fi

echo "OK order=$CODE credits=$C"
TUVI_SESSION=$SESSION
TUVI_ACCOUNT=$ACCOUNT
TUVI_CREDITS=$C

# Family pass: FAMILY_MONTH paid by a simulated transfer -> the "family" feature; then one saved relative.
call POST "$PAYMENT/orders" "{\"account_id\":\"$ACCOUNT\",\"site\":\"tuvi\",\"product_code\":\"FAMILY_MONTH\",\"currency\":\"VND\",\"provider\":\"SEPAY\",\"adult_confirmed\":true}"
[ "$STATUS" = "201" ] || fail "POST /orders FAMILY_MONTH expected 201, got $STATUS: $JSON"
FAMILY_CODE=$(field code)
[ -n "$FAMILY_CODE" ] || fail "family order has no code"
OUT=$("$HERE/sepay-simulate.sh" "$PAYMENT" "$FAMILY_CODE" 89000 "$((TX + 2))") || fail "family payment simulation failed: $OUT"
grep -q 'HTTP 200' <<<"$OUT" || fail "family webhook not accepted: $OUT"
FAMILY=""
for _ in $(seq 1 30); do
  call GET "$IDENTITY/me/entitlements" "" "$TUVI_SESSION"
  [ "$STATUS" = "200" ] || fail "GET /me/entitlements expected 200, got $STATUS"
  if grep -qF '"family"' <<<"$JSON"; then FAMILY=1; break; fi
  sleep 0.5
done
[ -n "$FAMILY" ] || fail "no family feature within 15 s after the FAMILY_MONTH transfer: $JSON"
grep -qF '"kind":"FAMILY_MONTH"' <<<"$JSON" || fail "entitlements pass is not FAMILY_MONTH: $JSON"
[ "$(credits "$TUVI_SESSION")" = "$TUVI_CREDITS" ] || fail "a family pass changed the credits"
call POST "$IDENTITY/me/relatives" '{"relation":"me","label":"Mẹ","birth":{"birth":"1965-02-10T23:30","gender":"female"},"calendar":"VN"}' "$TUVI_SESSION"
[ "$STATUS" = "201" ] || fail "POST /me/relatives expected 201, got $STATUS"
RELATIVE=$(field id)
[ -n "$RELATIVE" ] || fail "relative has no id"
call GET "$IDENTITY/me/relatives" "" "$TUVI_SESSION"
[ "$STATUS" = "200" ] || fail "GET /me/relatives expected 200, got $STATUS"
grep -qF "\"id\":\"$RELATIVE\"" <<<"$JSON" || fail "the new relative is not listed"
echo "OK family order=$FAMILY_CODE relative=$RELATIVE"

# Username/password: sign-up (1 signup credit, a recovery code), login, and the same 401 for a wrong password.
# The Turnstile token is Cloudflare's dummy one: it passes with the e2e test secret and is ignored without a secret.
HUMAN="XXXX.DUMMY.TOKEN.XXXX"
USERNAME="smoke$(date +%s)"
PASSWORD="smoke-mat-khau-dai-$(date +%s)"
call POST "$IDENTITY/auth/password/signup" "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\",\"turnstile_token\":\"$HUMAN\"}"
[ "$STATUS" = "201" ] || fail "POST /auth/password/signup expected 201, got $STATUS: $JSON"
[ -n "$(field recovery_code)" ] || fail "sign-up returned no recovery_code"
SESSION=$(field session_token)
C=$(credits)
[ "$C" = "1" ] || fail "a password sign-up should hold the 1 signup credit, got '$C'"
call POST "$IDENTITY/auth/password/login" "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\",\"turnstile_token\":\"$HUMAN\"}"
[ "$STATUS" = "200" ] || fail "POST /auth/password/login expected 200, got $STATUS"
call POST "$IDENTITY/auth/password/login" "{\"username\":\"$USERNAME\",\"password\":\"wrong-password-0\",\"turnstile_token\":\"$HUMAN\"}"
[ "$STATUS" = "401" ] || fail "a wrong password expected 401, got $STATUS"
echo "OK password sign-up and login"

# Create a separate account for the same email and redeem a magic link only on astro.
call POST "$IDENTITY/guests" "" "" astro
[ "$STATUS" = "201" ] || fail "astro guest expected 201, got $STATUS"
ASTRO_GUEST=$(field session_token)
[ -n "$ASTRO_GUEST" ] || fail "missing astro guest session"
call POST "$IDENTITY/auth/magic-links" "{\"email\":\"$EMAIL\",\"lang\":\"vi\"}" "$ASTRO_GUEST" astro
[ "$STATUS" = "202" ] || fail "astro magic-link request expected 202, got $STATUS"
ASTRO_MSG=""
for _ in $(seq 1 20); do
  LIST=$(curl -sS "$MAILPIT/api/v1/messages?limit=1" | tr -d '\r\n') || fail "Mailpit unreachable"
  ASTRO_MSG=$(printf '%s' "$LIST" | sed -n 's/.*"messages":\[{"ID":"\([^"]*\)".*/\1/p')
  [ -n "$ASTRO_MSG" ] && [ "$ASTRO_MSG" != "$MSG_ID" ] && break
  sleep 0.5
done
[ -n "$ASTRO_MSG" ] && [ "$ASTRO_MSG" != "$MSG_ID" ] || fail "no new astro email arrived"
MAIL=$(curl -sS "$MAILPIT/api/v1/message/$ASTRO_MSG" | tr -d '\r\n') || fail "astro email unreadable"
grep -qF "$EMAIL" <<<"$MAIL" || fail "astro email addressed to a different test run"
grep -qF "Đăng nhập ${ASTRO_BRAND:-Star Keeper}" <<<"$MAIL" || fail "incorrect astro subject"
grep -qF "${ASTRO_MAIL_FROM:-no-reply@astro.localhost}" <<<"$MAIL" || fail "incorrect astro sender"
ASTRO_TOKEN=$(printf '%s' "$MAIL" | sed -n 's/.*login\/verify?token=\([A-Za-z0-9_-]*\).*/\1/p')
[ -n "$ASTRO_TOKEN" ] || fail "no token in astro magic link"
call POST "$IDENTITY/auth/magic-links/verify" "{\"token\":\"$ASTRO_TOKEN\"}" "$ASTRO_GUEST" astro
[ "$STATUS" = "200" ] || fail "astro magic-link verify expected 200, got $STATUS"
ASTRO_SESSION=$(field session_token)
ASTRO_ACCOUNT=$(field account_id)
[ -n "$ASTRO_SESSION" ] && [ -n "$ASTRO_ACCOUNT" ] || fail "missing astro session or account"
[ "$ASTRO_ACCOUNT" != "$TUVI_ACCOUNT" ] || fail "the same email shared an account across sites"
call GET "$IDENTITY/me" "" "$ASTRO_SESSION"
[ "$STATUS" = "401" ] || fail "astro session without header expected 401, got $STATUS"
[ "$(credits "$ASTRO_SESSION" astro)" = "1" ] || fail "astro signup bonus differs from 1"

call POST "$PAYMENT/orders" "{\"account_id\":\"$ASTRO_ACCOUNT\",\"site\":\"astro\",\"product_code\":\"CREDIT_5\",\"currency\":\"VND\",\"provider\":\"SEPAY\",\"adult_confirmed\":true}"
[ "$STATUS" = "201" ] || fail "astro order expected 201, got $STATUS"
ASTRO_CODE=$(field code)
[[ "$ASTRO_CODE" == CT* ]] || fail "astro order needs the CT prefix"
OUT=$("$HERE/sepay-simulate.sh" "$PAYMENT" "$ASTRO_CODE" 119000 "$((TX + 1))") || fail "astro payment simulation failed"
grep -q 'HTTP 200' <<<"$OUT" || fail "astro webhook not accepted"
for _ in $(seq 1 30); do
  C=$(credits "$ASTRO_SESSION" astro)
  [ "$C" = "6" ] && break
  sleep 0.5
done
[ "$C" = "6" ] || fail "astro wallet expected 6 credits, got '$C'"
[ "$(credits "$TUVI_SESSION")" = "$TUVI_CREDITS" ] || fail "astro purchase changed tuvi credits"

ASTRO_PASSWORD="smoke-astro-mat-khau-$(date +%s)"
call POST "$IDENTITY/auth/password/signup" "{\"username\":\"$USERNAME\",\"password\":\"$ASTRO_PASSWORD\",\"turnstile_token\":\"$HUMAN\"}" "" astro
[ "$STATUS" = "201" ] || fail "astro password sign-up expected 201, got $STATUS"
ASTRO_PASSWORD_ACCOUNT=$(field account_id)
call POST "$IDENTITY/auth/password/login" "{\"username\":\"$USERNAME\",\"password\":\"$ASTRO_PASSWORD\",\"turnstile_token\":\"$HUMAN\"}"
[ "$STATUS" = "401" ] || fail "astro password on tuvi expected 401, got $STATUS"
call POST "$IDENTITY/auth/password/login" "{\"username\":\"$USERNAME\",\"password\":\"$ASTRO_PASSWORD\",\"turnstile_token\":\"$HUMAN\"}" "" astro
[ "$STATUS" = "200" ] || fail "astro password login expected 200, got $STATUS"
[ -n "$ASTRO_PASSWORD_ACCOUNT" ] && [ "$(field account_id)" = "$ASTRO_PASSWORD_ACCOUNT" ] || fail "astro password account did not match sign-up"
echo "OK astro order=$ASTRO_CODE credits=$C"


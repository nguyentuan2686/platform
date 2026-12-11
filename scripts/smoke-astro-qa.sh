#!/usr/bin/env bash
# Usage: scripts/smoke-astro-qa.sh [IDENTITY_URL] [READING_URL] [MAILPIT_URL] (curl + jq)
set -euo pipefail
IDENTITY="${1:-http://localhost:8084}"
READING="${2:-http://localhost:8087}"
MAILPIT="${3:-http://localhost:8025}"
TOKEN="${INTERNAL_API_TOKEN:-local-test-internal-token}"
fail() { echo "FAIL: $*" >&2; exit 1; }

call() {
  local method="$1" url="$2" expected="$3" body="${4:-}" bearer="${5:-}" site="${6:-astro}"
  local args=(-sS --max-time 45 -w '\n%{http_code}' -X "$method" -H "X-Internal-Token: $TOKEN" -H "X-Site: $site")
  [ -z "$body" ] || args+=(-H "Content-Type: application/json; charset=utf-8" --data-binary @-)
  [ -z "$bearer" ] || args+=(-H "Authorization: Bearer $bearer")
  local response status
  response=$(printf '%s' "$body" | curl "${args[@]}" "$url") || fail "$method $url unreachable"
  status=$(printf '%s' "$response" | tail -n1)
  [ "$status" = "$expected" ] || fail "$method $url expected $expected, got $status"
  RESULT=$(printf '%s' "$response" | sed '$d' | tr -d '\r')
}

uuid() {
  local h
  h=$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')
  printf '%s-%s-4%s-a%s-%s' "${h:0:8}" "${h:8:4}" "${h:13:3}" "${h:17:3}" "${h:20:12}"
}

ask_body() {
  jq -cn --arg id "$1" --arg kind "$2" --arg q "$3"     '{reading_id:$id,kind:$kind,topic:"TinhCach",question:$q,lang:"vi"}'
}

event() { grep -Eq "^event: ?$1$" <<<"$RESULT" || fail "missing SSE event $1"; }

check_credit() {
  call GET "$IDENTITY/me/entitlements" 200 '' "$SESSION"
  jq -e --argjson amount "$1" '.credits == $amount' <<<"$RESULT" >/dev/null || fail "unexpected credit balance"
}

case_id=$(uuid)
EMAIL="astro-qa-${case_id}@example.test"
call POST "$IDENTITY/guests" 201
GUEST=$(jq -er .session_token <<<"$RESULT")
call POST "$IDENTITY/guests" 201 '' '' tuvi
OTHER_SITE=$(jq -er .session_token <<<"$RESULT")
call POST "$READING/astro/qa/readings" 401 "$(ask_body "$case_id" FREE 'Mặt Trời trong lá số nói gì?')" "$OTHER_SITE"
call POST "$IDENTITY/auth/magic-links" 202 "$(jq -cn --arg email "$EMAIL" '{email:$email,lang:"vi"}')" "$GUEST"
MAIL_ID=""
for _ in {1..25}; do
  MAIL_ID=$(curl -fsS --max-time 8 "$MAILPIT/api/v1/messages?limit=20" |
    jq -r --arg email "$EMAIL" 'first(.messages[] | select(any(.To[]?; .Address == $email)) | .ID) // empty')
  [ -z "$MAIL_ID" ] || break
  sleep 1
done
[ -n "$MAIL_ID" ] || fail "no astrology test email"
MAIL_TOKEN=$(curl -fsS --max-time 8 "$MAILPIT/api/v1/message/$MAIL_ID" |
    jq -r '[.Text // "", .HTML // ""] | join(" ") | match("[?&]token=([A-Za-z0-9_-]+)").captures[0].string')
[ -n "$MAIL_TOKEN" ] || fail "no token in the astrology test email"
call POST "$IDENTITY/auth/magic-links/verify" 200 "$(jq -cn --arg token "$MAIL_TOKEN" '{token:$token}')" "$GUEST"
SESSION=$(jq -er .session_token <<<"$RESULT")

case_second=$(date +%s)
BIRTH=$(printf '1990-04-%02dT%02d:%02d' $((case_second % 15 + 1)) $((case_second / 15 % 24)) $((case_second / 360 % 60)))
call PUT "$IDENTITY/me/astro-profile" 200 "$(jq -cn --arg birth "$BIRTH" '{
  label:"Astro QA smoke", houseSystem:"whole-sign", birth:{birth:$birth,zone:"Asia/Ho_Chi_Minh",
  lat:10.8,lon:106.7,placeLabel:"Smoke fixture",timeKnown:true}
}')" "$SESSION"
check_credit 1

call POST "$READING/astro/qa/readings" 200 "$(ask_body "$(uuid)" PAID 'Thiên Đỉnh trong bản đồ sao nói gì?')" "$SESSION"
event refused
check_credit 1

RID=$(uuid)
PAID=$(ask_body "$RID" PAID 'Mặt Trời trong bản đồ sao nói gì?')
call POST "$READING/astro/qa/readings" 200 "$PAID" "$SESSION"
event meta
event delta
event "done"
check_credit 0
call POST "$READING/astro/qa/readings" 200 "$PAID" "$SESSION"
event "done"
check_credit 0

# a new point: "giải thích thêm" would show the Sun passage again, which a follow-up never repeats
call POST "$READING/astro/qa/readings/$RID/follow-ups" 200   "$(jq -cn --arg id "$(uuid)" '{message_id:$id,question:"Còn Mặt Trăng của tôi thì sao?"}')" "$SESSION"
event "done"
call GET "$READING/astro/qa/readings/$RID" 200 '' "$SESSION"
jq -e '.answer_source == "llm" and (.messages | length) == 2' <<<"$RESULT" >/dev/null || fail "history mismatch"
call POST "$READING/astro/qa/readings" 409 "$(ask_body "$(uuid)" PAID 'Mặt Trời trong bản đồ sao nói gì?')" "$SESSION"
jq -e '.reason == "no_credits"' <<<"$RESULT" >/dev/null || fail "no-credits reason missing"
call POST "$READING/astro/qa/readings" 200 "$(ask_body "$(uuid)" FREE 'Pluto trong bản đồ sao nói gì?')" "$SESSION"
event refused
call POST "$READING/astro/qa/readings" 200 "$(ask_body "$(uuid)" FREE 'Mặt Trời trong bản đồ sao nói gì?')" "$SESSION"
event "done"
call GET "$READING/astro/qa/free-quota" 200 '' "$SESSION"
jq -e '.used == 1' <<<"$RESULT" >/dev/null || fail "free quota mismatch"
echo "OK astro Q&A paid, refund, replay, follow-up, free quota and site isolation"

#!/usr/bin/env bash
# Usage: scripts/smoke-reading-astro.sh [READING_URL] [IDENTITY_URL] (curl + jq)
# Uses throwaway site-scoped guest sessions against the real identity, reading and chart services.
set -euo pipefail
READING="${1:-http://localhost:8087}"
IDENTITY="${2:-http://localhost:8084}"
TOKEN="${INTERNAL_API_TOKEN:-local-test-internal-token}"
fail() { echo "FAIL: $*" >&2; exit 1; }

call() {
  local method="$1" url="$2" expected="$3" payload="${4:-}" bearer="${5:-}" site="${6:-astro}"
  local args=(-sS --max-time 15 -w '\n%{http_code}' -X "$method" -H "X-Internal-Token: $TOKEN" -H "X-Site: $site")
  [ -z "$payload" ] || args+=(-H 'Content-Type: application/json' --data "$payload")
  [ -z "$bearer" ] || args+=(-H "Authorization: Bearer $bearer")
  local response status
  response=$(curl "${args[@]}" "$url") || fail "$method $url unreachable"
  status=$(printf '%s' "$response" | tail -n 1)
  [ "$status" = "$expected" ] || fail "$method $url expected $expected, got $status"
  JSON=$(printf '%s' "$response" | sed '$d')
}

call POST "$IDENTITY/guests" 201
SESSION=$(jq -er .session_token <<<"$JSON")
call POST "$READING/astro/readings/basic" 409 '{"lang":"vi"}' "$SESSION"
jq -e '.status == 409 and has("trace_id")' <<<"$JSON" >/dev/null || fail "missing-profile problem"

call POST "$IDENTITY/guests" 201 '' '' tuvi
OTHER_SITE=$(jq -er .session_token <<<"$JSON")
call POST "$READING/astro/readings/basic" 401 '{"lang":"vi"}' "$OTHER_SITE"

save_profile() {
  call PUT "$IDENTITY/me/astro-profile" 200 "$(jq -cn --argjson known "$1" '{
    label: "F2.3 smoke fixture", houseSystem: "placidus",
    birth: {birth: "1994-03-12T08:30", zone: "Europe/Oslo", lat: 78.22, lon: 15.65,
      placeLabel: "Smoke fixture", timeKnown: $known}
  }')" "$SESSION"
}
save_profile true
call POST "$READING/astro/readings/basic" 200 '{"lang":"vi"}' "$SESSION"
jq -e '.lang == "vi" and .timeKnown and .houseSystem == "whole-sign" and .houseFallback == "whole-sign"
  and ([.sections[].id] == ["opening","sun","moon","planets","angles","houses","aspects"])
  and (.sections[1].status == "available")' <<<"$JSON" >/dev/null || fail "known birth and Placidus fallback"
BASIC=$(jq -Sc . <<<"$JSON")
case "$JSON" in *1994-03-12*|*78.22*|*15.65*|*source_ref*|*"Smoke fixture"*) fail "basic exposed profile metadata";; esac
call POST "$READING/astro/readings/basic" 200 '{"lang":"vi"}' "$SESSION"
[ "$(jq -Sc . <<<"$JSON")" = "$BASIC" ] || fail "basic reading changed for the same input"

save_profile false
call POST "$READING/astro/readings/basic" 200 '{"lang":"vi"}' "$SESSION"
jq -e '(.timeKnown | not) and (has("houseFallback") | not)
  and ([.sections[].id] | all(. != "angles" and . != "houses"))
  and ([.notices[].code] | index("unknown-birth-time") != null)' <<<"$JSON" >/dev/null || fail "unknown birth time"

# Over consecutive local dates, the Moon enters a sign at least once. Assert the section only when engine supplies ingress.
ingress=""
for day in 09 10 11 12; do
  call POST "$READING/astro/readings/today" 200 "{\"lang\":\"vi\",\"date\":\"2026-03-$day\",\"viewerZone\":\"Asia/Ho_Chi_Minh\"}" "$SESSION"
  jq -e '.moon.houseBasis == "solar" and .viewerZone == "Asia/Ho_Chi_Minh"
    and ([.notices[].code] == ["solar-house"])
    and ([.sections[].id] | .[:4] == ["opening","moon-phase","moon-sign","moon-house"])
    and (.sections[-1].id == "transit-aspects")' <<<"$JSON" >/dev/null || fail "today uses solar houses"
  if jq -e 'has("moonIngress")' <<<"$JSON" >/dev/null; then
    jq -e '.moonIngress.at | test("^[0-2][0-9]:[0-5][0-9]$")' <<<"$JSON" >/dev/null || fail "invalid ingress time"
    jq -e '.sections[4].id == "moon-ingress" and .sections[4].status == "available"' <<<"$JSON" >/dev/null || fail "missing ingress section"
    ingress="ok"
  else
    jq -e '[.sections[].id] | all(. != "moon-ingress")' <<<"$JSON" >/dev/null || fail "unexpected ingress section"
  fi
done
[ "$ingress" = "ok" ] || fail "no ingress during smoke window"
call DELETE "$IDENTITY/me/astro-profile" 204 '' "$SESSION"
echo "OK basic, Placidus fallback, unknown time, daily solar house, ingress and site isolation"

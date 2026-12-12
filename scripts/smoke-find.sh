#!/usr/bin/env bash
# Usage: scripts/smoke-find.sh [FIND_URL] [IDENTITY_URL]   (curl + jq + base64)
# Needs find-svc, identity-svc, Postgres (local compose, --profile app; Redpanda only if identity-svc wants it).
# Flow: password sign-up on site "find" -> profile -> one post per domain -> public GET of each -> list LOST_ITEM
#       in the province -> JPEG upload to the pet post (served back) -> delete one post.
set -euo pipefail
FIND="${1:-http://localhost:8088}"
IDENTITY="${2:-http://localhost:8084}"
TOKEN="${INTERNAL_API_TOKEN:-local-test-internal-token}"
HUMAN="XXXX.DUMMY.TOKEN.XXXX"
fail() { echo "FAIL: $*" >&2; exit 1; }

# call METHOD URL EXPECTED_STATUS [JSON_BODY [BEARER]] -> sets JSON (body of the response)
call() {
  local method="$1" url="$2" expected="$3" payload="${4:-}" bearer="${5:-}"
  local args=(-sS --max-time 20 -w '\n%{http_code}' -X "$method" -H "X-Internal-Token: $TOKEN" -H 'X-Site: find')
  [ -z "$payload" ] || args+=(-H 'Content-Type: application/json' --data "$payload")
  [ -z "$bearer" ] || args+=(-H "Authorization: Bearer $bearer")
  local response status
  response=$(curl "${args[@]}" "$url") || fail "$method $url unreachable"
  status=$(printf '%s' "$response" | tail -n 1)
  [ "$status" = "$expected" ] || fail "$method $url expected $expected, got $status: $response"
  JSON=$(printf '%s' "$response" | sed '$d')
}

STAMP=$(date +%s)
call POST "$IDENTITY/auth/password/signup" 201 "$(jq -cn --arg u "smokefind$STAMP" --arg p "smoke-mat-khau-dai-$STAMP" --arg t "$HUMAN" \
  '{username: $u, password: $p, turnstile_token: $t}')"
SESSION=$(jq -er .session_token <<<"$JSON")

# Without a profile a post is refused; the profile needs consent and 16+.
call GET "$FIND/find/me/profile" 404 '' "$SESSION"
call PUT "$FIND/find/me/profile" 200 '{"gender":"MALE","birth_year":1990,"consent":true}' "$SESSION"
jq -e '.birth_year == 1990 and .age >= 30' <<<"$JSON" >/dev/null || fail "profile shape"

call GET "$FIND/find/catalog/provinces?q=ha%20noi&limit=3" 200
jq -e 'any(.[]; .code == "ha-noi")' <<<"$JSON" >/dev/null || fail "province search finds ha-noi"

YESTERDAY=$(date -u -d '-1 day' +%F)
FROM=$(date -u -d '+3 days' +%F)
TO=$(date -u -d '+5 days' +%F)
MOVE_IN=$(date -u -d '+20 days' +%F)
LOC='{"province_new":"ha-noi","ward":"Cầu Giấy"}'

mkpost() { # domain side extra-json -> id
  jq -cn --arg d "$1" --arg s "$2" --argjson loc "$LOC" --argjson extra "$3" '{domain: $d, side: $s, location: $loc} + $extra'
}
LOST=$(mkpost LOST_ITEM LOST "{\"event_date\":\"$YESTERDAY\",\"attributes\":{\"category\":\"doc.national_id\",\"color\":\"xanh\"},\"doc_number\":\"001092001234\",\"doc_holder_name\":\"Nguyen Van A\"}")
PET=$(mkpost PET LOST "{\"event_date\":\"$YESTERDAY\",\"attributes\":{\"species\":\"dog\",\"breed\":\"dog.poodle\",\"collar\":true}}")
PURPOSE=$(mkpost PURPOSE SEEK "{\"date_from\":\"$FROM\",\"date_to\":\"$TO\",\"attributes\":{\"topic\":\"travel.trip\",\"people_needed\":3}}")
ROOMMATE=$(mkpost ROOMMATE SEEK "{\"attributes\":{\"areas\":[\"Cầu Giấy\"],\"want_gender\":\"ANY\",\"budget_min\":0,\"budget_max\":4000000,\"move_in_date\":\"$MOVE_IN\",\"has_room\":false}}")

create() { call POST "$FIND/find/posts" 201 "$1" "$SESSION"; jq -er .id <<<"$JSON"; }
LOST_ID=$(create "$LOST")
PET_ID=$(create "$PET")
PURPOSE_ID=$(create "$PURPOSE")
ROOMMATE_ID=$(create "$ROOMMATE")

# Each post is public (no token), has a title, and never carries document data or the owner.
for pair in "$LOST_ID:LOST_ITEM" "$PET_ID:PET" "$PURPOSE_ID:PURPOSE" "$ROOMMATE_ID:ROOMMATE"; do
  id="${pair%%:*}"; domain="${pair##*:}"
  call GET "$FIND/find/posts/$id" 200
  jq -e --arg d "$domain" '.domain == $d and .status == "OPEN" and (.title | length > 0) and .mine == false' <<<"$JSON" >/dev/null \
    || fail "public view of $domain post"
  case "$JSON" in *001092001234*|*"Nguyen Van A"*|*owner*) fail "$domain post leaked private data";; esac
done
call GET "$FIND/find/posts/$LOST_ID" 200 '' "$SESSION"
jq -e '.mine == true' <<<"$JSON" >/dev/null || fail "owner sees mine=true"

call GET "$FIND/find/posts?domain=LOST_ITEM&province=ha-noi" 200
jq -e --arg id "$LOST_ID" 'any(.items[]; .id == $id)' <<<"$JSON" >/dev/null || fail "LOST_ITEM list holds the new post"
jq -e 'all(.items[]; .domain == "LOST_ITEM")' <<<"$JSON" >/dev/null || fail "list filters by domain"

# Image: an 8x8 JPEG to the pet post; it is served back as image/jpeg and shows as the thumbnail.
JPEG_FILE=$(mktemp)
trap 'rm -f "$JPEG_FILE"' EXIT
base64 -d >"$JPEG_FILE" <<<"/9j/4AAQSkZJRgABAgAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAAIAAgDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwCx1/z/AJ9f175+YoooA//Z"
UPLOAD=$(curl -sS --max-time 20 -w '\n%{http_code}' -H "X-Internal-Token: $TOKEN" -H 'X-Site: find' -H "Authorization: Bearer $SESSION" \
  -F "file=@$JPEG_FILE;type=image/jpeg" "$FIND/find/posts/$PET_ID/images") || fail "image upload unreachable"
[ "$(printf '%s' "$UPLOAD" | tail -n 1)" = "201" ] || fail "image upload expected 201: $UPLOAD"
IMAGE_ID=$(printf '%s' "$UPLOAD" | sed '$d' | jq -er .id)
TYPE=$(curl -sS --max-time 20 -o /dev/null -w '%{content_type} %{http_code}' -H "X-Internal-Token: $TOKEN" "$FIND/find/images/$IMAGE_ID") || fail "image fetch unreachable"
[ "$TYPE" = "image/jpeg 200" ] || fail "image served as '$TYPE'"
call GET "$FIND/find/posts/$PET_ID" 200
jq -e --arg i "$IMAGE_ID" '.images | map(.id) == [$i]' <<<"$JSON" >/dev/null || fail "pet post lists the image"

call GET "$FIND/find/me/posts" 200 '' "$SESSION"
jq -e '.items | length == 4' <<<"$JSON" >/dev/null || fail "me/posts lists the four posts"

call DELETE "$FIND/find/posts/$ROOMMATE_ID" 204 '' "$SESSION"
call GET "$FIND/find/posts/$ROOMMATE_ID" 404
echo "OK profile, four domains, public view, list, image upload and delete"

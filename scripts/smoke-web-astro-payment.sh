#!/usr/bin/env bash
# Local fixture only. The existing simulator sends a synthetic webhook.
set -euo pipefail
BASE="${1:-http://localhost:3002}"
PAYMENT="${2:-http://localhost:8085}"
HERE=$(cd "$(dirname "$0")" && pwd)
cookies=$(mktemp)
trap 'rm -f "$cookies"' EXIT
request() {
  curl -fsS --max-time 25 -b "$cookies" -c "$cookies" -H "Origin: $BASE" \
    -H 'Content-Type: application/json' "$@"
}
request "$BASE/api/products" | jq -e 'any(.[]; .code == "CREDIT_5")' >/dev/null
signup=$(jq -cn --arg user "f25smoke$(date +%s%N)" \
  '{username: $user[0:30], password: "local-fixture-only-checkout-password", turnstile_token: "XXXX.DUMMY.TOKEN.XXXX"}')
request -d "$signup" "$BASE/api/auth/signup" | jq -e '.signedIn and has("recoveryCode")' >/dev/null
request "$BASE/api/entitlements" | jq -e '.credits == 1' >/dev/null
order=$(request -d '{"product_code":"CREDIT_5","adult_confirmed":true}' "$BASE/api/orders")
jq -e '.status == "PENDING" and (.code | startswith("CT")) and
  .payment.kind == "VIETQR" and .payment.account_number == "0000000000" and
  (.payment.qr_image_url | test("^https://(img[.]vietqr[.]io|qr[.]sepay[.]vn)/"))' <<<"$order" >/dev/null
id=$(jq -r '.order_id' <<<"$order")
code=$(jq -r '.code' <<<"$order")
tx=$(date +%s%N)
bash "$HERE/sepay-simulate.sh" "$PAYMENT" "$code" 119000 "$tx" | tail -n 1 | grep -qx 'HTTP 200'
bash "$HERE/sepay-simulate.sh" "$PAYMENT" "$code" 119000 "$tx" | tail -n 1 | grep -qx 'HTTP 200'
for _ in $(seq 1 20); do
  status=$(request "$BASE/api/orders/$id" | jq -r '.status')
  credits=$(request "$BASE/api/entitlements" | jq -r '.credits')
  if [[ "$status" == PAID && "$credits" == 6 ]]; then
    echo 'OK astrology web signup, test QR, paid order and idempotent credits'
    exit 0
  fi
  sleep 1
done
echo "Expected PAID and 6 credits, got $status and $credits" >&2
exit 1

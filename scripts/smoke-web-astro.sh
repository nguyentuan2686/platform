#!/usr/bin/env bash
set -euo pipefail
BASE="${1:-http://localhost:3002}"
get() { curl -fsS --max-time 25 "$BASE$1"; }
get /health/ready | jq -e '.status == "UP"' >/dev/null
landing=$(get /vi)
grep -q 'Bản đồ sao của riêng bạn' <<<"$landing"
get '/api/places?q=Ha%20Noi' | jq -e 'any(.[]; .id == "1581130" and .zone == "Asia/Bangkok")' >/dev/null
knowledge=$(get /vi/cung-hoang-dao/bach-duong)
grep -q 'Mặt Trời' <<<"$knowledge"
echo "OK astrology web, place lookup and zodiac knowledge"

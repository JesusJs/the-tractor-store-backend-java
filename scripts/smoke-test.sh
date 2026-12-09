#!/usr/bin/env bash
# End-to-end smoke test of a running backend (spec 006, FR-020): readiness, catalog, stock, session
# cookie, an order and its receipt with the same session. Exits 0 when every step passes; on the
# first failure prints "FAILED: <step> (<reason>)" to stderr and exits 1. Places one real order.
#
#   scripts/smoke-test.sh                                  # local demo (docker compose --profile demo)
#   BASE_URL=http://127.0.0.1:8080 scripts/smoke-test.sh   # any other instance with the prod profile
#                                                          # (with dev the Secure cookie check fails)
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:5271}"
# Only the SKU is fixed; name, price and image come from the catalog (seed V3/V4, never copied here).
SKU="${SKU:-CL-01-GR}"
PRODUCT_ID="${SKU%-*}"

for tool in curl jq; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "FAILED: setup ($tool is required)" >&2
    exit 1
  fi
done

current=""
step() {
  current="$1"
  printf '%-10s' "$current"
}
ok() { echo "OK${1:+ ($1)}"; }
fail() {
  echo "FAILED"
  echo "FAILED: $current ($1)" >&2
  exit 1
}

# Sets $status and $body (not in a subshell, so fail can exit the script). The session cookie is
# always sent as an explicit header, never through curl's cookie jar.
status=""
body=""
call() {
  local out
  out="$(curl -sS --max-time 5 -w '\n%{http_code}' "$@")" || fail "no response from $BASE_URL"
  status="${out##*$'\n'}"
  body="${out%$'\n'*}"
}

# Prints a jq filter applied to $body; exits non-zero when $body is not JSON or the value is
# null/false (jq -e), so callers write: x="$(field '.id')" || fail "no id".
field() { jq -er "$1" <<<"$body" 2>/dev/null; }

step readiness
call "$BASE_URL/actuator/health/readiness"
[[ "$status" == 200 ]] || fail "HTTP $status"
readiness="$(field '.status')" || fail "invalid JSON"
[[ "$readiness" == UP ]] || fail "status is not UP"
ok

step catalog
call "$BASE_URL/api/v1/catalog/stores"
[[ "$status" == 200 ]] || fail "HTTP $status"
store_id="$(field '.[0].id')" || fail "no stores"
ok "store $store_id"

step stock
call "$BASE_URL/api/v1/inventory/$SKU"
[[ "$status" == 200 ]] || fail "HTTP $status"
stock="$(field '.stock')" || fail "invalid JSON"
[[ "$stock" =~ ^[0-9]+$ && "$stock" -gt 0 ]] ||
  fail "$SKU has no stock; run DB_PORT=<port> scripts/reset-demo-stock.sh"
ok "$SKU=$stock"

step session
headers="$(mktemp)"
trap 'rm -f "$headers"' EXIT
call -D "$headers" "$BASE_URL/api/v1/cart"
[[ "$status" == 200 ]] || fail "HTTP $status"
cookie_line="$(grep -i '^set-cookie: ts_session=' "$headers" | tr -d '\r' || true)"
[[ -n "$cookie_line" ]] || fail "no ts_session cookie"
session="$(sed -E 's/^[^=]*=([^;]*).*/\1/' <<<"$cookie_line")"
grep -qi '; *secure' <<<"$cookie_line" || fail "ts_session cookie is not Secure"
ok

step order
call "$BASE_URL/api/v1/catalog/products/$PRODUCT_ID"
[[ "$status" == 200 ]] || fail "product $PRODUCT_ID: HTTP $status"
# The item is built like the front's cart: product data from the catalog, variantName = SKU
# (docs/api-contract.md, OrderReceiptItem). The backend ignores everything but variantId/quantity.
payload="$(jq -e --arg store "$store_id" --arg sku "$SKU" '{
  firstName: "Smoke", lastName: "Test", storeId: $store, extraPickups: "",
  items: [{productId: .id, variantId: $sku, productName: .name, variantName: $sku,
           price: .price, quantity: 1, image: .image}]}' <<<"$body" 2>/dev/null)" ||
  fail "product $PRODUCT_ID: invalid JSON"
call -D "$headers" -X POST -H "Cookie: ts_session=$session" \
  -H 'Content-Type: application/json' --data "$payload" "$BASE_URL/api/v1/orders"
if [[ "$status" == 409 && "$(field '.code' || true)" == OUT_OF_STOCK ]]; then
  fail "OUT_OF_STOCK; run DB_PORT=<port> scripts/reset-demo-stock.sh"
fi
[[ "$status" == 201 ]] || fail "HTTP $status"
grep -qi '^location: ' "$headers" || fail "no Location header"
order_id="$(field '.id')" || fail "no id in the receipt"
ok "$order_id"

step receipt
call -H "Cookie: ts_session=$session" "$BASE_URL/api/v1/orders/$order_id"
[[ "$status" == 200 ]] || fail "HTTP $status"
receipt_id="$(field '.id')" || fail "no id in the receipt"
[[ "$receipt_id" == "$order_id" ]] || fail "different order id"
ok

echo OK

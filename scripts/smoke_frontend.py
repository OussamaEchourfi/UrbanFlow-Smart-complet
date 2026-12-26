#!/usr/bin/env python3
"""
Smoke test d'intégration du frontend Next.js et de son proxy /api vers api-gateway.
Bibliothèque standard Python uniquement.
"""

import argparse
import json
import os
import sys
import urllib.error
import urllib.request


def http_call(base_url: str, method: str, path: str, body=None, headers=None, timeout: int = 30):
    url = base_url.rstrip("/") + path
    req_headers = {}
    data_bytes = None
    if body is not None:
        data_bytes = json.dumps(body).encode("utf-8")
        req_headers["Content-Type"] = "application/json"
    if headers:
        req_headers.update(headers)

    req = urllib.request.Request(url, data=data_bytes, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            resp_headers = {k.lower(): v for k, v in resp.headers.items()}
            return resp.status, resp_headers, raw
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8", errors="replace")
        resp_headers = {k.lower(): v for k, v in err.headers.items()} if err.headers else {}
        return err.code, resp_headers, raw


def main() -> int:
    parser = argparse.ArgumentParser(description="Smoke test d'intégration du frontend")
    parser.add_argument("--front", default="http://frontend:3000", help="URL du frontend")
    args = parser.parse_args()

    analyst_user = os.environ.get("GATEWAY_ANALYST_USERNAME", "")
    analyst_pass = os.environ.get("GATEWAY_ANALYST_PASSWORD", "")
    if not analyst_user or not analyst_pass:
        print("ERREUR : GATEWAY_ANALYST_USERNAME et GATEWAY_ANALYST_PASSWORD requis.", file=sys.stderr)
        return 2

    results = []

    def record(name: str, ok: bool, details: str):
        print(f"[{'PASS' if ok else 'FAIL'}] {name} — {details}")
        results.append((name, ok, details))

    base = args.front

    # 1. GET / -> 200 HTML + security headers
    st, hdrs, raw = http_call(base, "GET", "/")
    is_html = "<html" in raw.lower() or "<!doctype html" in raw.lower()
    record("1. GET / -> 200 HTML", st == 200 and is_html, f"HTTP {st}, html={is_html}")

    xcto = hdrs.get("x-content-type-options")
    xfo = hdrs.get("x-frame-options")
    record(
        "2. Security headers (X-Content-Type-Options, X-Frame-Options)",
        xcto == "nosniff" and xfo == "DENY",
        f"X-Content-Type-Options={xcto}, X-Frame-Options={xfo}",
    )

    # 3. GET /login -> 200
    st, _, raw = http_call(base, "GET", "/login")
    record("3. GET /login -> 200", st == 200 and "<html" in raw.lower(), f"HTTP {st}")

    # 4. GET /healthz -> 200 {"status":"ok"}
    st, _, raw = http_call(base, "GET", "/healthz")
    parsed_health = json.loads(raw) if raw.strip().startswith("{") else {}
    record("4. GET /healthz -> 200", st == 200 and parsed_health.get("status") == "ok", f"HTTP {st}, body={raw.strip()}")

    # 5. POST /api/auth/login via proxy
    st, _, raw = http_call(base, "POST", "/api/auth/login", body={"username": analyst_user, "password": analyst_pass})
    login_data = json.loads(raw) if raw.strip().startswith("{") else {}
    token = login_data.get("accessToken")
    record("5. POST /api/auth/login via proxy -> 200", st == 200 and bool(token), f"HTTP {st}, role={login_data.get('role')}")

    if not token:
        print("Arrêt : impossible d'obtenir un jeton via le proxy frontend.", file=sys.stderr)
        return 1

    # 6. GET /api/graph sans jeton -> 401
    st, _, _ = http_call(base, "GET", "/api/graph")
    record("6. GET /api/graph unauthenticated -> 401", st == 401, f"HTTP {st}")

    # 7. GET /api/graph avec jeton -> 200, 50 capteurs
    st, _, raw = http_call(base, "GET", "/api/graph", headers={"Authorization": f"Bearer {token}"})
    graph_data = json.loads(raw) if raw.strip().startswith("{") else {}
    sensor_count = len(graph_data.get("sensors", [])) if isinstance(graph_data, dict) else 0
    record("7. GET /api/graph authenticated -> 200 (50 sensors)", st == 200 and sensor_count == 50, f"HTTP {st}, sensors={sensor_count}")

    # 8. POST /api/predictions via proxy -> 201
    st, _, raw = http_call(
        base,
        "POST",
        "/api/predictions",
        body={"sensorId": 1, "modelType": "GCN_LSTM", "referenceTime": "2012-06-07T13:30:00Z"},
        headers={"Authorization": f"Bearer {token}"},
    )
    pred_data = json.loads(raw) if raw.strip().startswith("{") else {}
    record(
        "8. POST /api/predictions via proxy -> 201",
        st == 201 and pred_data.get("requestedBy") == analyst_user,
        f"HTTP {st}, id={pred_data.get('id')}, requestedBy={pred_data.get('requestedBy')}",
    )

    print("\n" + "=" * 95)
    print(f"{'TEST CASE':<62} | {'STATUS':<6} | DETAILS")
    print("-" * 95)
    passed = 0
    for name, ok, details in results:
        if ok:
            passed += 1
        print(f"{name:<62} | {('PASS' if ok else 'FAIL'):<6} | {details}")
    print("=" * 95)
    print(f"TOTAL : {passed}/{len(results)} PASS")

    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())

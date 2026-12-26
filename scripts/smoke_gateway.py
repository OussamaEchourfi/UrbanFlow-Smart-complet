#!/usr/bin/env python3
"""
Tests d'intégration de bout en bout de api-gateway (UrbanFlow Smart).
Bibliothèque standard Python uniquement (urllib, hmac, hashlib, base64, json).
Ne journalise jamais JWT_SECRET ni la valeur des jetons JWT.
"""

import argparse
import base64
import hashlib
import hmac
import json
import os
import sys
import time
import urllib.error
import urllib.request


def b64url_encode(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def forge_hs256_jwt(payload: dict, secret: str) -> str:
    header = {"alg": "HS256", "typ": "JWT"}
    header_b64 = b64url_encode(json.dumps(header, separators=(",", ":")).encode("utf-8"))
    payload_b64 = b64url_encode(json.dumps(payload, separators=(",", ":")).encode("utf-8"))
    signing_input = f"{header_b64}.{payload_b64}".encode("ascii")
    sig = hmac.new(secret.encode("utf-8"), signing_input, hashlib.sha256).digest()
    return f"{header_b64}.{payload_b64}.{b64url_encode(sig)}"


def forge_alg_none_jwt(payload: dict) -> str:
    header = {"alg": "none", "typ": "JWT"}
    header_b64 = b64url_encode(json.dumps(header, separators=(",", ":")).encode("utf-8"))
    payload_b64 = b64url_encode(json.dumps(payload, separators=(",", ":")).encode("utf-8"))
    return f"{header_b64}.{payload_b64}."


def http_call(base_url: str, method: str, path: str, body=None, headers=None, timeout: int = 30):
    url = base_url.rstrip("/") + path
    req_headers = {}
    data_bytes = None
    if body is not None:
        if isinstance(body, (dict, list)):
            data_bytes = json.dumps(body).encode("utf-8")
            req_headers["Content-Type"] = "application/json"
        elif isinstance(body, bytes):
            data_bytes = body
        else:
            data_bytes = str(body).encode("utf-8")
    if headers:
        req_headers.update(headers)

    req = urllib.request.Request(url, data=data_bytes, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            resp_headers = {k.lower(): v for k, v in resp.headers.items()}
            parsed = None
            if raw.strip():
                try:
                    parsed = json.loads(raw)
                except Exception:
                    parsed = None
            return resp.status, resp_headers, parsed, raw
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8", errors="replace")
        resp_headers = {k.lower(): v for k, v in err.headers.items()} if err.headers else {}
        parsed = None
        if raw.strip():
            try:
                parsed = json.loads(raw)
            except Exception:
                parsed = None
        return err.code, resp_headers, parsed, raw


def main() -> int:
    parser = argparse.ArgumentParser(description="Smoke test d'intégration de api-gateway")
    parser.add_argument("--api", default="http://api-gateway:8080", help="URL de base de api-gateway")
    parser.add_argument("--with-ratelimit", action="store_true", help="Exécute le test 429 RATE_LIMITED en dernier")
    args = parser.parse_args()

    admin_user = os.environ.get("GATEWAY_ADMIN_USERNAME", "")
    admin_pass = os.environ.get("GATEWAY_ADMIN_PASSWORD", "")
    analyst_user = os.environ.get("GATEWAY_ANALYST_USERNAME", "")
    analyst_pass = os.environ.get("GATEWAY_ANALYST_PASSWORD", "")
    jwt_secret = os.environ.get("JWT_SECRET", "")

    if not all([admin_user, admin_pass, analyst_user, analyst_pass, jwt_secret]):
        print("ERREUR : Variables GATEWAY_ADMIN_*, GATEWAY_ANALYST_* et JWT_SECRET requises.", file=sys.stderr)
        return 2

    results = []

    def record(name: str, ok: bool, details: str):
        status_str = "PASS" if ok else "FAIL"
        print(f"[{status_str}] {name} — {details}")
        results.append((name, ok, details))

    base = args.api

    # 1. Sans jeton
    st, _, body, _ = http_call(base, "GET", "/actuator/health")
    record("1a. Public GET /actuator/health", st == 200 and isinstance(body, dict) and body.get("status") == "UP",
           f"HTTP {st}, status={body.get('status') if isinstance(body, dict) else body}")

    for label, method, path, payload in [
        ("1b. Unauth GET /api/sensors -> 401", "GET", "/api/sensors", None),
        ("1c. Unauth GET /api/graph -> 401", "GET", "/api/graph", None),
        ("1d. Unauth POST /api/predictions -> 401", "POST", "/api/predictions", {"sensorId": 1}),
    ]:
        st, _, body, _ = http_call(base, method, path, body=payload)
        code = body.get("code") if isinstance(body, dict) else None
        record(label, st == 401 and code == "UNAUTHORIZED", f"HTTP {st}, code={code}")

    # 2. Login + /me
    st, _, body, _ = http_call(base, "POST", "/api/auth/login",
                               body={"username": admin_user, "password": "wrong_password_xyz"})
    code = body.get("code") if isinstance(body, dict) else None
    record("2a. Login wrong password -> 401 INVALID_CREDENTIALS",
           st == 401 and code == "INVALID_CREDENTIALS", f"HTTP {st}, code={code}")

    st_adm, _, body_adm, _ = http_call(base, "POST", "/api/auth/login",
                                       body={"username": admin_user, "password": admin_pass})
    admin_token = body_adm.get("accessToken") if isinstance(body_adm, dict) else None
    record("2b. Login ADMIN -> 200",
           st_adm == 200 and bool(admin_token) and body_adm.get("role") == "ADMIN",
           f"HTTP {st_adm}, role={body_adm.get('role') if isinstance(body_adm, dict) else None}")

    st_ana, _, body_ana, _ = http_call(base, "POST", "/api/auth/login",
                                       body={"username": analyst_user, "password": analyst_pass})
    analyst_token = body_ana.get("accessToken") if isinstance(body_ana, dict) else None
    record("2c. Login ANALYSTE -> 200",
           st_ana == 200 and bool(analyst_token) and body_ana.get("role") == "ANALYSTE",
           f"HTTP {st_ana}, role={body_ana.get('role') if isinstance(body_ana, dict) else None}")

    if not admin_token or not analyst_token:
        print("Impossible de poursuivre sans jetons valides.", file=sys.stderr)
        return 1

    ana_hdr = {"Authorization": f"Bearer {analyst_token}"}
    adm_hdr = {"Authorization": f"Bearer {admin_token}"}

    st, _, body, _ = http_call(base, "GET", "/api/auth/me", headers=ana_hdr)
    record("2d. GET /api/auth/me (analyste)",
           st == 200 and isinstance(body, dict)
           and body.get("username") == analyst_user and body.get("role") == "ANALYSTE",
           f"HTTP {st}, body={body}")

    # 3. ANALYSTE
    st, _, body, _ = http_call(base, "GET", "/api/sensors?size=3", headers=ana_hdr)
    record("3a. ANALYSTE GET /api/sensors?size=3 -> 200",
           st == 200 and isinstance(body, dict) and len(body.get("content", [])) == 3,
           f"HTTP {st}, count={len(body.get('content', [])) if isinstance(body, dict) else None}")

    st, _, body, _ = http_call(base, "GET", "/api/graph/adjacency", headers=ana_hdr)
    record("3b. ANALYSTE GET /api/graph/adjacency -> 200",
           st == 200 and isinstance(body, dict) and len(body.get("sensorIds", [])) == 50,
           f"HTTP {st}, sensors={len(body.get('sensorIds', [])) if isinstance(body, dict) else None}")

    st, _, body, _ = http_call(base, "GET", "/api/observations/summary", headers=ana_hdr)
    record("3c. ANALYSTE GET /api/observations/summary -> 200",
           st == 200 and isinstance(body, dict) and body.get("sensorCount") == 50,
           f"HTTP {st}, observationCount={body.get('observationCount') if isinstance(body, dict) else None}")

    for label, method, path, payload in [
        ("3d. ANALYSTE POST /api/sensors -> 403", "POST", "/api/sensors", {"externalId": 999, "name": "X"}),
        ("3e. ANALYSTE GET /api/data/imports -> 403", "GET", "/api/data/imports", None),
        ("3f. ANALYSTE POST /api/data/import -> 403", "POST", "/api/data/import", b""),
    ]:
        st, _, body, _ = http_call(base, method, path, body=payload, headers=ana_hdr)
        code = body.get("code") if isinstance(body, dict) else None
        record(label, st == 403 and code == "FORBIDDEN", f"HTTP {st}, code={code}")

    spoof_headers = dict(ana_hdr)
    spoof_headers["X-Auth-User"] = "hacker"
    spoof_headers["X-Auth-Role"] = "ADMIN"
    st, _, pred_ana, _ = http_call(
        base, "POST", "/api/predictions",
        body={"sensorId": 1, "modelType": "GCN_LSTM", "referenceTime": "2012-06-07T13:30:00Z"},
        headers=spoof_headers,
    )
    req_by = pred_ana.get("requestedBy") if isinstance(pred_ana, dict) else None
    pred_id = pred_ana.get("id") if isinstance(pred_ana, dict) else None
    record("3g. ANALYSTE POST /api/predictions (anti-spoof X-Auth-User) -> 201",
           st == 201 and req_by == analyst_user and pred_id is not None,
           f"HTTP {st}, id={pred_id}, requestedBy={req_by}")

    st, _, comp_body, _ = http_call(base, "GET", f"/api/predictions/{pred_id}/comparison", headers=ana_hdr)
    record("3h. ANALYSTE GET /api/predictions/{id}/comparison -> 200",
           st == 200 and isinstance(comp_body, dict) and comp_body.get("nbPoints") == 3,
           f"HTTP {st}, mae={comp_body.get('mae') if isinstance(comp_body, dict) else None}")

    # 4. ADMIN
    st, _, body, _ = http_call(base, "GET", "/api/data/imports", headers=adm_hdr)
    record("4a. ADMIN GET /api/data/imports -> 200",
           st == 200 and isinstance(body, dict) and "content" in body,
           f"HTTP {st}, totalElements={body.get('totalElements') if isinstance(body, dict) else None}")

    st, _, body, _ = http_call(base, "POST", "/api/sensors",
                               body={"externalId": 9, "name": "Duplicate"}, headers=adm_hdr)
    code = body.get("code") if isinstance(body, dict) else None
    record("4b. ADMIN POST /api/sensors (externalId=9) -> 409 SENSOR_ALREADY_EXISTS",
           st == 409 and code == "SENSOR_ALREADY_EXISTS",
           f"HTTP {st}, code={code}")

    st, _, pred_adm, _ = http_call(
        base, "POST", "/api/predictions",
        body={"sensorId": 1, "modelType": "LSTM", "referenceTime": "2012-06-07T13:30:00Z"},
        headers=adm_hdr,
    )
    req_by_adm = pred_adm.get("requestedBy") if isinstance(pred_adm, dict) else None
    record("4c. ADMIN POST /api/predictions -> 201 (requestedBy=admin)",
           st == 201 and req_by_adm == admin_user,
           f"HTTP {st}, id={pred_adm.get('id') if isinstance(pred_adm, dict) else None}, requestedBy={req_by_adm}")

    trace_hdr = dict(adm_hdr)
    trace_hdr["X-Trace-Id"] = "trace-test-123"
    st, resp_hdrs, body, _ = http_call(base, "GET", "/api/sensors/9999", headers=trace_hdr)
    resp_trace = resp_hdrs.get("x-trace-id")
    body_trace = body.get("traceId") if isinstance(body, dict) else None
    code = body.get("code") if isinstance(body, dict) else None
    record("4d. ADMIN GET /api/sensors/9999 + X-Trace-Id propagation -> 404",
           st == 404 and code == "SENSOR_NOT_FOUND"
           and resp_trace == "trace-test-123" and body_trace == "trace-test-123",
           f"HTTP {st}, code={code}, headerTrace={resp_trace}, bodyTrace={body_trace}")

    # 5. Jetons forgés
    now = int(time.time())
    expired_jwt = forge_hs256_jwt(
        {"iss": "urbanflow-gateway", "sub": analyst_user, "role": "ANALYSTE", "iat": now - 7200, "exp": now - 3600},
        jwt_secret,
    )
    st, _, body, _ = http_call(base, "GET", "/api/sensors", headers={"Authorization": f"Bearer {expired_jwt}"})
    record("5a. Forged expired JWT -> 401", st == 401, f"HTTP {st}, code={body.get('code') if isinstance(body, dict) else None}")

    hacker_role_jwt = forge_hs256_jwt(
        {"iss": "urbanflow-gateway", "sub": "intruder", "role": "HACKER", "iat": now, "exp": now + 3600},
        jwt_secret,
    )
    st, _, body, _ = http_call(base, "GET", "/api/sensors", headers={"Authorization": f"Bearer {hacker_role_jwt}"})
    record("5b. Forged unknown role HACKER (valid sig) -> 403",
           st == 403 and isinstance(body, dict) and body.get("code") == "FORBIDDEN",
           f"HTTP {st}, code={body.get('code') if isinstance(body, dict) else None}")

    other_secret_jwt = forge_hs256_jwt(
        {"iss": "urbanflow-gateway", "sub": admin_user, "role": "ADMIN", "iat": now, "exp": now + 3600},
        "another_secret_completely_different_with_more_than_32_bytes_0000",
    )
    st, _, body, _ = http_call(base, "GET", "/api/sensors", headers={"Authorization": f"Bearer {other_secret_jwt}"})
    record("5c. Forged wrong-secret JWT -> 401", st == 401, f"HTTP {st}, code={body.get('code') if isinstance(body, dict) else None}")

    alg_none_jwt = forge_alg_none_jwt(
        {"iss": "urbanflow-gateway", "sub": admin_user, "role": "ADMIN", "iat": now, "exp": now + 3600}
    )
    st, _, body, _ = http_call(base, "GET", "/api/sensors", headers={"Authorization": f"Bearer {alg_none_jwt}"})
    record("5d. Forged alg=none JWT -> 401", st == 401, f"HTTP {st}, code={body.get('code') if isinstance(body, dict) else None}")

    # 6. Route inconnue & actuator non exposé
    st, _, body, _ = http_call(base, "GET", "/api/inconnu", headers=ana_hdr)
    code = body.get("code") if isinstance(body, dict) else None
    record("6a. Authenticated unknown route GET /api/inconnu -> 404 ROUTE_NOT_FOUND",
           st == 404 and code == "ROUTE_NOT_FOUND", f"HTTP {st}, code={code}")

    st_no_tok, _, _, _ = http_call(base, "GET", "/actuator/env")
    st_adm_tok, _, _, _ = http_call(base, "GET", "/actuator/env", headers=adm_hdr)
    record("6b. GET /actuator/env blocked (401/404, never 200)",
           st_no_tok in (401, 404) and st_adm_tok in (401, 404) and st_no_tok != 200 and st_adm_tok != 200,
           f"unauth=HTTP {st_no_tok}, admin=HTTP {st_adm_tok}")

    # 7. CORS
    st, hdrs, _, _ = http_call(
        base, "OPTIONS", "/api/predictions",
        headers={
            "Origin": "http://localhost:3000",
            "Access-Control-Request-Method": "POST",
            "Access-Control-Request-Headers": "Authorization,Content-Type",
        },
    )
    allow_origin = hdrs.get("access-control-allow-origin")
    record("7a. CORS preflight allowed Origin http://localhost:3000",
           st == 200 and allow_origin == "http://localhost:3000",
           f"HTTP {st}, Access-Control-Allow-Origin={allow_origin}")

    st_evil, hdrs_evil, _, _ = http_call(
        base, "OPTIONS", "/api/predictions",
        headers={
            "Origin": "http://evil.example",
            "Access-Control-Request-Method": "POST",
        },
    )
    record("7b. CORS preflight rejected Origin http://evil.example -> 403",
           st_evil == 403 and "access-control-allow-origin" not in hdrs_evil,
           f"HTTP {st_evil}")

    # 8. Rate limit (optionnel, à exécuter en dernier)
    if args.with_ratelimit:
        got_429 = False
        retry_after_val = None
        err_code = None
        attempt_hit = 0
        for i in range(1, 20):
            st, hdrs, body, _ = http_call(
                base, "POST", "/api/auth/login",
                body={"username": analyst_user, "password": "bad_password_for_ratelimit"},
            )
            if st == 429:
                got_429 = True
                attempt_hit = i
                retry_after_val = hdrs.get("retry-after")
                err_code = body.get("code") if isinstance(body, dict) else None
                break
        record("8. Login rate limit -> 429 RATE_LIMITED + Retry-After",
               got_429 and err_code == "RATE_LIMITED" and bool(retry_after_val),
               f"hitOnAttempt={attempt_hit}, code={err_code}, Retry-After={retry_after_val}")

    # Tableau récapitulatif final
    print("\n" + "=" * 105)
    print(f"{'TEST CASE':<62} | {'STATUS':<6} | DETAILS")
    print("-" * 105)
    passed = 0
    for name, ok, details in results:
        if ok:
            passed += 1
        print(f"{name:<62} | {('PASS' if ok else 'FAIL'):<6} | {details}")
    print("=" * 105)
    print(f"TOTAL : {passed}/{len(results)} PASS")

    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())

# IAM Phase 5 — login and bearer access

## Web configuration

The servlet application requires `JWT_SECRET_BASE64` at startup. Generate at least 32 random bytes with a cryptographically secure generator and supply standard padded Base64 through a protected environment variable. Missing, malformed, short and single-byte-repeated values fail startup. Length checks cannot establish randomness. Never use a passphrase or put signing keys, passwords, authorization headers or tokens in source control, logs or URLs. The non-web demo provisioning command has no JWT dependency.

| Setting | Default | Purpose |
| --- | --- | --- |
| `resolveai.security.jwt.issuer` | `https://resolveai.local` | Local issuer identifier, no discovery request |
| `resolveai.security.jwt.audience` | `resolveai-api` | Required audience |
| `resolveai.security.jwt.ttl` | `30m` | Positive whole-second lifetime |
| `resolveai.security.cors.origins` | `http://localhost:4200,http://127.0.0.1:4200` | Exact Angular development origins |

Use HTTPS outside a loopback development session and replace the local CORS list with approved origins. Keep the key stable across restarts when tokens should survive them. Changing the single HS256 key invalidates outstanding tokens. Every holder of this symmetric key can issue tokens. There is no multi-key rotation, refresh flow or per-token revocation store.

## API contract

- `POST /api/auth/login` accepts JSON string fields `username` and `password`. Success returns `accessToken`, `tokenType` (Bearer), `expiresIn` (seconds) and `user`. Invalid credentials produce HTTP 401 with `{"error":"INVALID_CREDENTIALS"}`. The service uses the existing BCrypt verification rules, including compatibility with older hashes. It performs a dummy BCrypt comparison for missing, inactive or unusable accounts to reduce timing differences.
- `GET /api/auth/me` accepts `Authorization: Bearer <access token>` and returns the current user. Both user representations contain only `userId`, `username`, `displayName`, `active` and `roles`. Role order is unspecified. Sensitive responses use Cache-Control no-store.
- `GET /actuator/health` is public with basic status only. Unspecified routes are denied. Missing or invalid bearer credentials return HTTP 401 with `UNAUTHORIZED`. Denied authenticated requests return HTTP 403 with `FORBIDDEN`. Browser preflight is limited to the configured auth paths, origins, methods and headers.
- The login filter allows ten attempts per direct peer address per UTC minute with a global cap of 100 attempts per process per minute. All attempts count. HTTP 429 returns `LOGIN_RATE_LIMITED` and Retry-After 60. This is a bounded in-memory MVP control. Fixed window boundaries permit bursts. Restarts reset counters and instances do not share them. Shared proxies can group users, and the global limit can affect unrelated callers. Review trusted proxy handling and upstream throttling before production.

Spring Security Resource Server uses Nimbus to verify the HS256 signature, issuer, audience, positive decimal Long subject and required expiration. Future not-before times are rejected. Keep clocks synchronized. JWTs contain subject ID, issuer, audience, issue time, expiry and a unique token ID. They contain no authority, user profile or credential fields. After verification, IAM reloads account status and roles from MySQL on every protected request. A missing or inactive account fails closed. Each active assignment becomes `ROLE_<RoleCode>`. A finance role alone can never authorize an invoice transition without an active scoped review assignment and business checks.

Bearer access is stateless. No form login, HTTP Basic or session authentication is enabled. CSRF protection is disabled for the header-only, non-cookie API. Revisit this decision before introducing browser-managed credentials. Password changes do not revoke existing tokens. An unexpired token may work again after account reactivation. Avoid browser persistent storage for bearer tokens. Login audit persistence is outside this phase.

## Local verification

Run from `backend/resolveai-api`. The test suite generates separate ephemeral keys. For the integration suite, configure the guarded local test schema and its dedicated credentials in Zsh.

```zsh
(
  set -e
  set +x
  export TEST_DB_USERNAME=resolveai_test_app TEST_FLYWAY_USERNAME=resolveai_test_migrator
  read -rs 'TEST_DB_PASSWORD?Test runtime password: '; echo
  read -rs 'TEST_FLYWAY_PASSWORD?Test migration password: '; echo
  export TEST_DB_PASSWORD TEST_FLYWAY_PASSWORD
  ./mvnw -o -Dtest=ResolveAiApplicationTests,CredentialServiceIntegrationTest test
  ./mvnw -o test
)
```

For local API checks, set the existing development DB_URL, DB_USERNAME, DB_PASSWORD, FLYWAY_USERNAME and FLYWAY_PASSWORD. Normal web startup runs Flyway. Do not activate demo provisioning. This example generates a new key for this process only.

```zsh
./mvnw -o -DskipTests package && (
  set -e
  set +x
  JWT_SECRET_BASE64=$(openssl rand -base64 32)
  export JWT_SECRET_BASE64
  java -jar target/resolveai-api-0.0.1-SNAPSHOT.jar --server.address=127.0.0.1
)
```

In another terminal check health, an anonymous 401, login, then authenticated current user. The Python client prompts privately and keeps the access token in memory. It prints only status and safe user information.

```sh
curl -i http://127.0.0.1:8080/actuator/health
curl -i http://127.0.0.1:8080/api/auth/me
python3 - <<'PY'
import getpass, http.client, json
conn = http.client.HTTPConnection("127.0.0.1", 8080, timeout=10)
body = json.dumps({"username": "demo.procurement", "password": getpass.getpass("Demo password: ")})
conn.request("POST", "/api/auth/login", body, {"Content-Type": "application/json"})
response = conn.getresponse()
print("login", response.status, response.getheader("Cache-Control"))
if response.status != 200:
    raise SystemExit(1)
login = json.load(response)
print(login["tokenType"], login["expiresIn"], login["user"])
conn.request("GET", "/api/auth/me", headers={"Authorization": "Bearer " + login["accessToken"]})
response = conn.getresponse()
print("me", response.status, response.getheader("Cache-Control"))
if response.status != 200:
    raise SystemExit(1)
print(json.load(response))
conn.close()
PY
```

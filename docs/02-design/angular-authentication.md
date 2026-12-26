# Phase 6 — Angular sign-in and workspace

## Run locally

Start the API using the [IAM web configuration](iam-authentication.md). Keep database credentials and JWT signing material exclusively on the server. Use the existing provisioned demo accounts.

From the repository root, install the locked dependencies on first use and start Angular.

```sh
cd frontend/angular-app
npm ci
npm start -- --host 127.0.0.1 --port 4200
```

Open http://127.0.0.1:4200/login. The default API origin is http://127.0.0.1:8080. The backend allows Angular on port 4200 at 127.0.0.1 or localhost by default.

For another deployment, import `API_ORIGIN` from `./core/api` in `src/app/app.config.ts` and add a provider to the existing providers array before building.

```ts
{ provide: API_ORIGIN, useValue: 'https://api.example.org' }
```

Use a trusted absolute origin without a path or trailing slash. Configure the backend CORS allowlist for the exact frontend origin. Use HTTPS outside loopback development. Browser configuration is public.

## Responsibilities and session lifecycle

The Angular 22 standalone app uses strict TypeScript and template checks. Under `src/app`, `core` owns the API types, session signals, HTTP interceptor, route guards and role definitions. `features/login` uses Reactive Forms and RxJS. The lazy `layout` workspace wraps `features/dashboard` and its informational role guides. `shared` contains the brand and icons.

1. The form submits the entered username and password to `POST /api/auth/login` without a bearer header or new-password length checks. Pending submissions block repeated clicks. The UI handles credential rejection, access denial, rate limiting and connectivity errors without displaying raw server errors.
2. The login token goes first to `GET /api/auth/me`. The service checks the active user, approved role codes, user ID and username before publishing the confirmed identity. The dashboard uses this current profile. Calling `currentUser()` and subscribing refreshes it. Role changes can remain invisible until another check or sign-in.
3. Use absolute URLs built from the configured origin for protected calls. The interceptor attaches the bearer header only within that origin's `/api/` namespace, excluding login. It blocks redirects on authenticated requests. A protected 401 clears the matching session and redirects once. Errors propagate without automatic retries. A 403 leaves the session intact.
4. Expiry follows `expiresIn`. Sign-out clears browser memory. Refreshing or opening a new tab requires another login. The app writes no JWT to cookies or browser storage. Closing a session locally cannot revoke a copied token. In-memory tokens still need protection against malicious scripts.
5. Angular prerenders only `/login`. Protected routes render in the client. Auth requests opt out of transfer caching. The server never needs a user's token to generate Angular HTML.

Route guards and navigation guide users. Spring Boot must enforce access on every protected operation. A finance role alone grants no invoice approval. Guides contain no live incident data or business actions.

## Verification

From `frontend/angular-app`, run the isolated tests and production build. Stop the development server before starting the built server on the same port.

```sh
npm test -- --watch=false
npm run build
PORT=4200 npm run serve:ssr:enterprise-frontend
```

- Visit `/dashboard` directly in a new tab. Confirm redirection to sign-in, keyboard navigation, password visibility and blank-field validation.
- With each demo account, enter the password manually. Confirm login followed by a successful profile request. Check the dashboard identity and the corresponding guide at `/procurement`, `/warehouse` or `/finance`. Follow a different role's URL within the same Angular session using a router link in a local test or the router harness. Expect `/access-denied`. Typing a URL in the address bar reloads the app and clears the session.
- Check the mobile menu and desktop sidebar. Sign out and use Back. Repeat with a refresh and with expiry. Protected content should require another sign-in.
- Use the mocked HTTP suite for 401, 403 and 429 scenarios without exhausting the live login rate limit. Never share network captures containing credentials or bearer headers.

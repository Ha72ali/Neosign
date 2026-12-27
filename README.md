# NeoSign

NeoSign is a multi-tenant electronic-signature application. It provides authenticated workspaces, PDF preparation and signing, guest signing links, completion PDFs, email invitations/reminders, audit evidence, tenant administration, and signed webhooks.

## Live application

- Frontend: https://neosign-test-delta.vercel.app/
- Source: https://github.com/Ha72ali/Neosign
- API deployment used by Vercel: `https://neosign-api-production.up.railway.app`

The frontend is an Angular application. Vercel serves the compiled SPA, proxies `/api/*` to the Railway API, and rewrites client-side routes to `index.html`. The API is a Spring Boot application backed by MySQL and Flyway migrations.

## Requirements

- Node.js 20+ and npm 11+
- Java 25 (the API `pom.xml` targets Java 25)
- MySQL 8.x, available locally on port `3307` by default
- Maven is not required locally; use the checked-in Maven wrapper

## Run locally

For the normal local development stack, run this single command from the repository root:

```powershell
.\start-neosign.cmd
```

For local development with a fresh Cloudflare public URL and correct invitation links, use:

```powershell
.\start-neosign-live.cmd
```

This starts MySQL and Angular, creates a Cloudflare quick tunnel, updates `NEOSIGN_PUBLIC_URL`, and then starts the API. Quick Tunnel URLs are temporary; resend any invitation created before the latest restart.

It starts MySQL, the Spring API, and Angular in separate windows. Cloudflare Tunnel is only a public proxy; it does not replace the API process. If Cloudflare is installed as a Windows service, it will continue running separately and should forward to `http://127.0.0.1:8081`.

### 1. Create the database

Create a database and user matching the defaults in `neosign-api/src/main/resources/application.properties`, or change the JDBC settings with environment variables/configuration. Flyway applies all migrations automatically at startup.

### 2. Start the API

PowerShell:

```powershell
cd D:\neosign
Copy-Item neosign-api\.env.local.example neosign-api\.env.local
# Edit neosign-api\.env.local and set DB_PASSWORD and JWT_SECRET.
.\start-backend.cmd
```

`JWT_SECRET` must be standard Base64 that decodes to exactly 32 bytes. Do not use a normal password, UUID, or a string containing hyphens as the JWT secret.

If you previously set an invalid secret in the current PowerShell window, remove it before using the script:

```powershell
Remove-Item Env:JWT_SECRET -ErrorAction SilentlyContinue
```

The script loads `neosign-api\.env.local`, validates the secret, and then starts the API. Do not run `mvnw.cmd spring-boot:run` directly with an old `JWT_SECRET` still set in the shell.

The API listens on `http://127.0.0.1:8081`.

### 3. Start the web application

```powershell
cd neosign-web
npm ci
npm start
```

Open `http://localhost:4200`. The development proxy in `neosign-web/proxy.conf.json` forwards API calls to the local API.

## Basic usage

1. Sign in to the workspace.
2. Open **Send** and upload a PDF.
3. Add recipients, define signing fields, and send the request.
4. Recipients use the invitation link to review and sign. A guest can sign without an account when the request allows guest signing.
5. Track progress in the signing hub and download the completed PDF and evidence report when all required participants finish.
6. Workspace administrators can manage users, tenants, email delivery, and webhook integrations. Platform administrators can manage tenants, users, and roles.

## Important API environment variables

Required in production:

| Variable | Purpose |
| --- | --- |
| `DB_PASSWORD` | MySQL password |
| `JWT_SECRET` | JWT signing secret |
| `NEOSIGN_ENCRYPTION_KEY` | Encryption key for protected integration data |
| `NEOSIGN_PUBLIC_URL` | Public frontend URL used in invitation links |

Email delivery uses `NEOSIGN_EMAIL_ENABLED`, `NEOSIGN_SMTP_HOST`, `NEOSIGN_SMTP_PORT`, `NEOSIGN_SMTP_USERNAME`, `NEOSIGN_SMTP_PASSWORD`, and `NEOSIGN_EMAIL_FROM`. Webhooks and reminders are disabled by default; enable them with `NEOSIGN_WEBHOOKS_ENABLED=true` and `NEOSIGN_REMINDERS_ENABLED=true`. Production malware scanning should use `NEOSIGN_MALWARE_MODE=REQUIRED` with a reachable ClamAV service.

Never commit secrets, `.env` files, database dumps, private keys, or generated `dist`/`target` output.

## Verification commands

```powershell
cd neosign-web
npm run build
npm test -- --watch=false

cd ..\neosign-api
./mvnw.cmd test
```

## Deployment

### Vercel frontend

Set the Vercel project root to the repository root and keep the repository `vercel.json` rewrites. Use:

- Install command: `cd neosign-web && npm ci`
- Build command: `cd neosign-web && npm run build`
- Output directory: `neosign-web/dist/neosign-web/browser`

Every push to `main` can trigger a Vercel deployment when the GitHub repository is connected to the Vercel project. Confirm that the `/api/*` rewrite points to the currently deployed API URL.

### API

Deploy `neosign-api` with its Dockerfile/Railway configuration, then set the production environment variables above and run the database migrations during startup. The API must allow the Vercel origin in its CORS configuration and must be reachable over HTTPS.

## Project layout

- `neosign-web/` — Angular frontend
- `neosign-api/` — Spring Boot API and Flyway migrations
- `neosign-deployment/` — local/deployment compose configuration
- `neosign-tests/` — additional project test assets
- `docs/` — supporting documentation


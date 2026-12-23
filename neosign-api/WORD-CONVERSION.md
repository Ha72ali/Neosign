# Signing time and Word conversion

## Signing time

MySQL already stores signing_submissions.submitted_at as TIMESTAMP(6) with a database default. Both the authenticated and guest paths read its epoch microseconds inside the submission transaction. They use that instant for the signed audit event and for every filled signature or initials field in that submission. API callers cannot supply the instant. Audit hashes still use the UTC string. Display uses Asia/Kolkata. Existing signed output bytes and historical hashes stay unchanged. No migration or backfill is needed.

The renderer reserves caption space within each field, under its visible border. It uses the crop box and rotation transform. Very small fields may have small labels. New draft placements cannot overlap another signature. The sender should reserve blank space on the original page. Preview and download read the stored signed output. The existing completion notification to the request creator attaches the integrity-checked PDF. Mail providers may reject large attachments.

## Local worker

Use a trusted local Linux-container Docker engine with the current context on the same PC. The backend process must be able to invoke the Docker CLI. Do not expose the Docker socket to an application container or set a remote Docker context. Build the worker from the API directory.

```powershell
docker build --target word-worker -t neosign-word:1 .
```

Configure the existing ClamAV service with current definitions, NEOSIGN_MALWARE_MODE=REQUIRED, NEOSIGN_CLAMAV_HOST and NEOSIGN_CLAMAV_PORT. Check the application properties for the scanner settings. Word uploads are refused when scanning is disabled. Both the Word file and converted PDF must pass scanning. Plain PDF uploads continue through their normal path.

The worker receives one document via stdin in a disposable, non-root container. No host directories or credentials are mounted. Limits include 10 MiB input, 48 MiB total DOCX expansion, 1,500 entries, 128 MiB temporary storage, 384 MiB container memory, one CPU, 64 processes, 35 seconds for LibreOffice and 50 seconds for Docker. The API admits one conversion per JVM and applies the configured output size and page limits. Links and embedded objects can cause conservative rejection. Fonts may be substituted. The image needs regular rebuilds with patched packages. The memory limit applies to the worker, not the JVM or scanner.

## Release gate

Do not deploy this API configuration on Railway without validating a supported isolated runtime, scanner availability and concurrent memory headroom there. The default API image has no Docker socket or converter. The separate Dockerfile build target does not provision a runtime. Do not use an unrestricted local LibreOffice fallback. Do not enable the frontend before the API is ready.

For regression checks run the Maven package phase, the Angular test suite with --watch=false and the Angular production build. Inspect target/caption-*.pdf after running SigningCaptionTest. For an integration test, use synthetic files and a private database and SMTP sink. Exercise DOC, DOCX and PDF, verify both signed and unsigned pages, and compare downloaded bytes with the creator notification attachment.

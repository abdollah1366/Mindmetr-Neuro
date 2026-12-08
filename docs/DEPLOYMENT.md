# Mindmetr Neuro technical and deployment guide

## Android Studio and local development

Open `apps/android` in Android Studio. Use JDK 17 or 21 for Gradle, Android SDK 36 and Build Tools 36.0.0. The wrapper pins Gradle 8.13. The Android app requires API 26 or newer. Persian is the initial Compose locale and direction. The profile settings can switch to English and LTR.

```sh
cd apps/android
./gradlew :app:assembleDevelopmentDebug :app:testDevelopmentDebugUnitTest
./gradlew :app:connectedDevelopmentDebugAndroidTest
./gradlew :app:bundleProductionRelease
```

The development APK is under `app/build/outputs/apk/development/debug/`. The production AAB is under `app/build/outputs/bundle/productionRelease/`. Release builds enable R8. Set `MINDMETR_SIGNING_STORE`, `MINDMETR_SIGNING_PASSWORD`, `MINDMETR_SIGNING_ALIAS` and `MINDMETR_SIGNING_KEY_PASSWORD` in the release build environment to sign distribution artifacts.

| Variant | Application ID | Base URL |
| --- | --- | --- |
| Development | `ir.mindmetr.neuro.dev` | `http://10.0.2.2:3000/api/v1/` |
| Staging | `ir.mindmetr.neuro.staging` | `https://staging.neuro.mindmetr.ir/api/v1/` |
| Production | `ir.mindmetr.neuro` | `https://neuro.mindmetr.ir/api/v1/` |

The HTTP exception applies to the Android emulator host in development. All other variants enforce HTTPS.

## Backend and editorial accounts

Run `docker compose up --build api` from the repository root. The API listens on local port 3000. View health at `/api/v1/health`, OpenAPI at `/api/v1/openapi.json`, and the editorial panel at `/admin`. For host development, install `backend/requirements.txt` in a Python 3.12 virtual environment and run `python -m uvicorn backend.main:app --port 3000 --no-access-log`.

Register separate accounts through the Android app or the API. From the service's trusted shell, run `docker compose exec api python -m backend.manage USERNAME editor`, repeating for the independent medical reviewer and publishing administrator with roles `reviewer` and `admin`. Credentials are created at registration and existing sessions are invalidated when the role changes.

To import bilingual ECT draft content, run `docker compose exec api python -m backend.seed_ect`. The importer leaves existing revisions intact. In the panel, submit a draft, sign in as the independent reviewer to approve it, then sign in as the administrator to publish it. Publish parent records before their children. For corrections, create a new revision with the same ID. It becomes visible following approval and publication.

Plain text blocks are newline-delimited. A line beginning with `image:https://` or `video:https://` renders as a Coil illustration or Media3 video. Use approved HTTPS asset hosting for reviewed illustrations and videos. For single-choice quizzes and final assessments, the first nonempty line is the question and subsequent lines are choices. Translations preserve choice order. The editorial form uses a one-based answer index. The backend grades the exact published revision that was attempted. Certificates are issued when the account passes all current final assessments directly under a module.

## Offline and Telegram

Room caches the catalog and stores an account-scoped outbox. The save action marks text for offline reading. Images and videos are fetched on demand. WorkManager retries transient sync failures when connected. Attempts have client-generated IDs and completion is monotonic. Bookmark conflicts resolve to the server's value. API validation controls which client learning records are accepted. Server-side consent withdrawal clears learning records and revokes Telegram linking.

For Telegram, set `TELEGRAM_BOT_TOKEN` and a randomly generated `MINDMETR_BOT_API_KEY` in a secret store or local ignored `.env`. Start the service with `docker compose --profile telegram up --build`. Use one polling replica per bot token. From Android's profile screen request a verification code, then use `/start CODE` in a private chat with the bot. The code expires after five minutes and is consumed atomically. The bot reads and writes learning data through the API. The bot's credentials remain server side.

## Deployment and verification

Put the API behind a TLS reverse proxy, expose only the intended ports, restrict editorial access as appropriate, and rate-limit authentication and bot endpoints at the edge. Keep one API deployment and a persistent SQLite volume with scheduled SQLite-aware backups. Test restores before rollout. The Docker default binds port 3000 to localhost.

After domain and distribution credentials are approved, serve the contents of [assetlinks.example.json](assetlinks.example.json) at `https://neuro.mindmetr.ir/.well-known/assetlinks.json`, using the actual distribution certificate fingerprint. For Google Play App Signing use the Play app signing certificate. On a device, run `adb shell pm verify-app-links --re-verify ir.mindmetr.neuro` and inspect results using `adb shell pm get-app-links ir.mindmetr.neuro`.

Run backend tests from the root with `python -m unittest discover -s backend/tests -v`. The OpenAPI integration test verifies each Retrofit method and path. Android JVM tests cover refresh, HTTPS, wire fields, repository refresh and ViewModel loading. Android instrumentation covers Room isolation and RTL tab ordering.

Review the [project status](../PROJECT_STATUS.md) before publishing.

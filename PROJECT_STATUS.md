# Project status

The upstream repository was empty. The implementation uses Kotlin and Jetpack Compose and the requirements provided in this task as the baseline.

## Implemented

- Android Gradle project, checksum-pinned wrapper, version catalog, API 26 minimum, API 36 target, development/staging/production flavors, release signing configuration and R8.
- Persian-first navigation, English locale, RTL/LTR, Material 3 themes, audience recommendations, cached catalog/search, loading/error/empty states, and pull-to-refresh.
- Data-driven content hierarchy, formatted text blocks, streamed illustrations/video, flashcards, questions, assessments, lesson completion, bookmarks, and certificate IDs.
- FastAPI, SQLite migrations, Docker Compose, account authentication and deletion, consent, role-based editorial API, and Persian admin panel.
- Versioned ECT draft curriculum and explicit submit, medical approval, and publication transitions. Twenty bilingual entries are available as drafts.
- Room text cache and outbox, account-scoped learning data, WorkManager retry, server-authoritative record versions and assessment grading, encrypted Android Keystore session storage, and HTTPS outside the development emulator.
- Telegram private commands, single-use account linking, shared progress, bookmarks, grades, certificate IDs and learning audience. Android App Link intent filters and a Digital Asset Links template.

## Decisions and known limitations

- SQLite keeps the shared account and editorial data in one transactional database in a single API deployment. Backups and deployment settings are described in [the guide](docs/DEPLOYMENT.md).
- Content uses a versioned hierarchy and line-based blocks. The catalog caches published text and offers a saved-lessons view. Offline media downloads and advanced rich layouts are pending.
- A certificate is a server-issued in-app identifier. A printable certificate and public verification are pending.
- Language and appearance are device preferences. The selected learning audience is shared with Telegram.
- Gradle declares all requested core and feature modules. Several feature modules currently reserve the boundaries and the active screens are composed in the app module. Separate onboarding and notification flows are pending.
- Media assets, a production curriculum sign-off, full review feedback tools, and deployment verification are pending. The ECT content remains unpublished by default.

## Verification

- Seven backend integration tests passed in the API container.
- Docker Compose configuration and admin JavaScript syntax passed their checks. The container served health and the admin route. The importer placed all twenty ECT entries in draft state.
- The Gradle wrapper built the development APK. Android build tools verified its debug signature, SDK levels, labels and adaptive icon.
- The production AAB built with R8 and passed ZIP integrity verification. The bundle is unsigned because distribution keys were unavailable.
- All eight JVM tests passed.
- The Room and RTL Compose instrumentation APK built. Device execution is pending. The Cloud host lacked KVM and had insufficient storage to start the software emulator. The repository includes an emulator CI job.

## Release gates

- An authorized medical reviewer and publishing administrator must approve the ECT curriculum and its production illustrations/videos.
- Distribution signing credentials, domain access for verified App Links, and a live Telegram bot token were unavailable in this environment.

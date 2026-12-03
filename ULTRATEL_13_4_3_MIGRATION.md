# UltraTel 13.4.3 migration

Pinned upstream: `ac44f6f261e74c46f0775e87860fd06669e61b09` (7403).
Stable starting point: `52c2f7416b7aba2f613b2bd9c149064bf76cc327`.
This branch is a work-in-progress; do not publish releases from it.

## Gates
- Review and resolve actual three-way conflicts, preserving the existing composer, share modes, menu, profile IDs, phone privacy and updater.
- Keep the existing application ID, signing identity and data compatibility. Do not enable passkeys merely by flipping a flag.
- Preserve native upstream libraries, submodule pins and build tooling.
- Export the official Android language catalog via langpack.getLanguages; use its official language codes as a reviewed JSON input to scripts/audit_ultratel_locales.py.
- Localize all user-facing custom strings, including updater and errors; remove hardcoded UI labels and use action IDs instead of localized text for behavior.
- The first seven locale additions cover the eleven already-declared UltraTel keys only; they do not represent complete localization of all features.
- Run the strict locale audit, compile, verify signature and test an in-place upgrade, including account retention, RTL and small screens. No release before those checks pass.

## Integration status — 2026-12-03
- Upstream 13.4.3 (7403) integrated with the UltraTel work branch using a two-parent merge.
- All 17 overlapping files reconciled; Java and resource trees checked against the common base and both parents. No unexpected non-overlapping changes in the checked Java, resources or buildSrc trees.
- Official JNI tree, prebuilt binaries, submodule pins and upstream Gradle infrastructure retained. Application package remains com.ultratel.messenger, with prior signing configuration and Firebase files preserved.
- Custom editor, share modes, menu, profile IDs, phone privacy, updater and 71 candidate locale files retained. The 32 custom string keys include editor and updater resources.
- This is a source-level integration, not a successful compile or runtime validation. No APK build, release or workflow dispatch has been performed. Review changed APIs and build preparation scripts before compilation. The live Android language catalog and device-level locale checks are pending.

## Pre-build audit — 2026-12-03

- Source baseline: `31d5c2beae8d029c058cce6fc0f31f798b5be4b0` (includes topic routing and updater validation fixes).
- Compared 1,548 native/module file and gitlink entries against the pinned upstream tree; all matched. 28 gitlinks and 64 prebuilt static archives were present. All 16 archives per ABI are present for arm64-v8a, armeabi-v7a, x86 and x86_64. This does not establish that a local recursive checkout or native link will succeed.
- Gradle wrapper 9.9.2, AGP 9.5.2, JDK 17 (project Java target), Android SDK 36, build tools 36.0.0, NDK 27.2.12479018, CMake 3.22.1. Keep the upstream versions; confirm the actual host can resolve the toolchain.
- The Rust bundle pins 1.99.1 and ships matching prebuilt archives. The old CI workflow pins 1.96.1, which is stale if native Rust archives need rebuilding. Do not run that workflow as part of this audit; ordinary APK builds should use the pinned prebuilt archives.
- The regular universal APK uses package `com.ultratel.messenger`, name 13.4.3, base code 7403 and output code 74039 (afat digit 9). Use the original UltraTel signing key; never generate a replacement for an in-place upgrade.
- 71 bundled locale folders and 142 custom message/updater XML files are present. Default English, Brazilian Portuguese, Traditional Chinese, Arabic and Japanese each contain the 32 custom keys with matching format placeholders and no duplicates in the inspected files. The full XML and live official language catalog audits remain pending.

### Local test build (no GitHub Actions, no publication)

Use an isolated, recursively initialized checkout of `work/ultratel-13.4.3` on a compatible Linux build host. Do not commit local credentials, signing keys or generated files.

```sh
git submodule sync --recursive
git submodule update --init --recursive
git submodule status --recursive
python3 scripts/audit_ultratel_locales.py --check-candidates
```

Verify there are no uninitialized or mismatched submodules in the status output. Install the SDK/NDK/CMake and a compatible JDK before invoking Gradle. Prepare the existing Telegram API credentials and original signing keystore using `scripts/prepare_ultratel_build.py` with the four existing ULTRATEL_* environment variables set securely on the local host (not in the shell history). The script changes tracked local files; never push those changes. Verify the existing icon assets; run the icon preparation script if needed.

After the candidate locale audit and environment checks pass, a test-only universal APK can be attempted:

```sh
./gradlew :TMessagesProj_App:assembleAfatRelease --no-daemon --stacktrace
```

Expected artifact: `TMessagesProj_App/build/outputs/apk/afat/release/app.apk`. Verify ZIP integrity, the Android package/version and APK signature, and compare the certificate fingerprint with the previous trusted UltraTel APK before installing. Run the strict locale audit against an exported official Android catalog before declaring full coverage or publishing. No APK has been built or runtime-tested by this audit.

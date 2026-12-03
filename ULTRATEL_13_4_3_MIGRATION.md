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

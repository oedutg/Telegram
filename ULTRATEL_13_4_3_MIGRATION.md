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

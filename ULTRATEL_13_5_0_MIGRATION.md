# UltraTel 13.5.0 migration

- Official Telegram source: 6121048fa20114a8a44534ffad0758a5587be63d (7494).
- Previous UltraTel branch: 55435c8b26df96bd5dd93c7af383f072eb7d79e9 (13.4.6).
- Common upstream base: 4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7.
- Preserve custom Edit & Send, recipient selector, menu, profile IDs, phone privacy, branding, updater, package and original signing configuration.
- Reconcile generated Telegram Chat/Dialog types in the custom native sharing and editing code; preserve new Telegram agent/provider rows and wallet refresh.
- Build only a test APK via the existing signed GitHub Actions workflow. No GitHub Release or automatic app update should be published before device-level testing.

Source integration does not establish successful compilation or runtime behavior. Verify the compile, APK manifest and certificate, then test on a spare device before distributing.

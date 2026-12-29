# FLUID UI system notification integration (development branch)

- Added a view-based LSPosed adapter for
  `ExpandableNotificationRow`, decorating the existing notification row
  background rather than replacing notification content or actions.
- Added a system-wide styling master switch, off by default.
- Added a UID-checked settings bridge from System UI to the app process.
- Added a conservative three-start / two-minute System UI restart-loop guard.
- Added pure Kotlin tests for the restart-loop guard.

## Known limitations

- The adapter targets View-based notification rows. Samsung Compose-based
  heads-up surfaces are not yet hooked.
- The adapter uses translucent tint and rounded corners; backdrop blur is not
  implemented.
- No rooted physical-device test has yet verified the hook, heads-up rendering,
  notification shade rendering, actions or System UI stability.
- Emulator tests cannot validate LSPosed injection or Samsung System UI.

Do not treat this development build as confirmed compatible until the
rooted-device checklist in [ARCHITECTURE.md](ARCHITECTURE.md) is completed.

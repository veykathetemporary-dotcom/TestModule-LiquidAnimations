# FLUID UI

An original liquid-glass customization app and LSPosed module for rooted Android 13+.

## Status

| Part | State |
| --- | --- |
| Real System UI notification row styling | Implemented as a first view-based adapter; requires device validation |
| Heads-up notifications | Styled only when the device renders them through the hooked notification-row View |
| Notification shade cards | Targeted through `ExpandableNotificationRow`; verify on each vendor build |
| Original notification content and actions | Preserved by decorating the existing row background rather than replacing its content |
| Compose-based Samsung heads-up surfaces | Not yet supported; need a live view/Compose hierarchy and runtime class details |
| Liquid animation preview | Works inside FLUID UI |
| Root check, System UI report and restart command | Built; physical-device verification required |
| Icon presets, Edge Glow, Now Bar and widgets | Not built |

## Enable system-wide styling

1. Install the APK and enable FLUID UI in LSPosed for **System UI** and **FLUID UI**.
2. Open FLUID UI → **Notifications** → enable **System-wide notification styling**.
3. Open **Phone** → **Restart System UI**.
4. Send a normal notification and inspect both the heads-up card and notification shade.

The master switch is off by default. If System UI starts three times within two minutes while styling is enabled, a conservative restart-loop guard disables styling. This is a restart heuristic, not proof of a crash. Re-enable the switch in FLUID UI to reset it.

## Compatibility and limitations

The first adapter targets the Android/Samsung View-based class
`com.android.systemui.statusbar.notification.row.ExpandableNotificationRow`.
It decorates the existing background and does not replace notification views,
actions, or intents. The device report lists Samsung Compose heads-up classes;
those paths are not hooked yet. No backdrop blur is claimed: Android does not
provide a consistent cross-vendor backdrop-blur API for arbitrary notification
rows.

The adapter uses defensive runtime class lookup and leaves the original row
untouched if the target class or hook is unavailable. Android 13+ is the app's
declared minimum, but this is not a claim that every Android version or OEM is
compatible.

## Build and verification

GitHub Actions runs Kotlin unit tests, builds the release APK, and performs an
Android emulator smoke test. The emulator test does not have root, LSPosed or
Samsung System UI and therefore cannot verify the real notification hook.

A rooted physical-device test is still required to confirm:
- the hook is loaded in the actual System UI process;
- the notification shade and heads-up card both use the targeted View class;
- action buttons, remote input, dismissal, grouping and expansion still work;
- no System UI crash or layout regression occurs.

See [architecture](docs/ARCHITECTURE.md), [recovery](docs/RECOVERY.md),
[release notes](docs/RELEASE_NOTES.md), and the [test report](docs/TEST_REPORT.md).

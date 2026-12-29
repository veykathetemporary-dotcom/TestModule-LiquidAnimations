# FLUID UI notification integration test report

## Scope

Development branch: `feature/systemui-liquid-notifications`

This report separates source-level and automated checks from physical-device
validation. The presence of a class or hook in source code is not proof that
the device actually renders a notification through that class.

## Implemented checks

- Added unit tests for the restart-loop guard:
  - first and second rapid starts remain enabled;
  - the third rapid start trips the guard;
  - a start outside the two-minute window resets the count;
  - a tripped guard does not automatically re-enable.
- Existing `LiquidModelTest` coverage remains in place.
- The GitHub Actions workflow builds the release APK, runs release unit tests,
  and performs an Android 15 emulator smoke test.
- The emulator smoke test verifies the app preview, notification listener,
  report-provider caller rejection and absence of an app crash. It does not
  validate a System UI visual hook.

## Build status

GitHub Actions run **52580062004** built the release APK and completed
`testReleaseUnitTest assembleRelease` successfully for source commit
`0f8483b292206920d69e018fa0468f4a5a7e98f0`. The APK artifact was uploaded.
The emulator smoke-test job was still running when this report was updated.
The latest branch changes after that source commit only update documentation and
the LSPosed entry-point comment; they do not alter executable source.

## Target-device status

The supplied Samsung System UI report identifies
`ExpandableNotificationRow`, `NotificationContentView`,
`HeadsUpManagerImpl` and `HeadsUpAppearanceController`, and also lists
Compose-based heads-up classes. The first adapter hooks the View-based
`ExpandableNotificationRow` lifecycle/background methods.

**Not yet verified on a rooted physical device:**

- LSPosed injection into the actual System UI process;
- visual change to notification shade cards;
- visual change to heads-up notifications;
- preservation of action buttons, remote input, dismissal, grouping and expansion;
- stability across System UI restarts and repeated notifications;
- Samsung Compose heads-up rendering.

## Known limitations

- Compose-based heads-up components are not hooked.
- The first adapter adds a rounded translucent accent surface; it does not yet
  play the preview's droplet reveal animation.
- Backdrop blur is not implemented.
- The restart-loop guard detects three System UI starts within two minutes. It
  cannot distinguish crashes from intentional rapid restarts.

Do not mark device compatibility as verified until the rooted-device checks
above are completed and the observed results are recorded.

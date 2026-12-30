# Architecture

## Current notification integration

FLUID UI remains one APK: the settings app, notification listener and LSPosed
module. The notification listener supplies live activity data to the app preview
and the System UI-hosted Now Bar. Real system-wide styling is performed inside
the System UI process.

`SystemUiLiquidNotifications` is a runtime adapter for
`com.android.systemui.statusbar.notification.row.ExpandableNotificationRow`.
It hooks row lifecycle/background update methods and adds a translucent,
rounded accent layer to the existing row background. It does not replace
notification content, RemoteViews, click listeners, action buttons or intents.
Because both the shade and some heads-up implementations use this row class,
they can receive the style when they use this View path.

`HeadsUpManagerImpl` manages heads-up lifecycle and pinning; it is not the
notification card renderer. The device report also lists Compose-based
heads-up classes. This adapter does not hook those Compose surfaces. A separate
Compose adapter requires a live runtime hierarchy and exact component lifecycle
on the target System UI build.

## Liquid Now Bar

The Now Bar is a SystemUI-hosted overlay using the shared AGSL LiquidView. It
reads the live notification snapshot through the private provider and prioritizes
media-session notifications, timer/alarm notifications, charging state, then
other active notifications. A tap expands the same surface with a spring-like
height animation; a long press sends the original notification content
PendingIntent. Track/title changes use a contained fragment-flight, impact-ring,
shake and cross-fade transition rather than replaying the full entrance every
time.

This is an initial functional overlay, not yet a verified replacement of
Samsung's native Now Bar. The native Samsung view has not been hidden because
its exact live class and lifecycle are not established by the repository alone;
blindly hiding guessed classes could remove unrelated SystemUI surfaces or
break native activity interactions. The overlay currently coexists with the
native implementation. Media information is sourced from media notifications,
not a direct MediaSessionManager controller. Timer support likewise depends on
the timer app publishing an active notification. Physical-device validation is
still required for the internal status-bar sub-panel window type.

## Settings bridge

The app stores settings in its private `fluid` preferences. System UI reads a
small configuration Bundle through the exported `ProbeProvider`. The provider
checks the calling UID's packages and accepts calls only from
`com.android.systemui`. The master switch defaults to off. Changing it
requires a System UI restart to refresh the injected adapter's cached settings.

## Safety and fallback

- Styling is opt-in and disabled by default.
- Hooks are installed by runtime reflection; missing classes/methods are logged
  and skipped rather than treated as fatal.
- The adapter decorates the existing row instead of rebuilding or intercepting
  notifications. The original notification content and action hierarchy remain.
- A restart-loop heuristic disables styling after three System UI starts within
  two minutes. This is not a reliable crash detector: rapid intentional restarts
  can also trip it. The user can re-enable styling in the app, which resets it.
- If the adapter cannot load or a row decoration throws, that row is left with
  its original behaviour. Disable FLUID UI in LSPosed for recovery if needed.

## Compatibility

The initial adapter is aimed at the standard View row class used by AOSP-derived
System UI and present in the supplied Samsung System UI report. The report
identifies One UI 9 / Android 17 on the target Galaxy S25, but class names alone
do not prove which heads-up path is actually instantiated. Samsung Compose
heads-up components are known to exist on that build and are not covered by this
adapter.

No backdrop blur is implemented. A translucent fill and subtle accent stroke
are used instead; true backdrop blur is not consistently available to an
injected child View across Android/OEM versions.

The app declares Android 13+ as its minimum because its preview uses AGSL.
The runtime notification adapter itself uses standard View/drawable APIs, but
that does not imply universal OEM compatibility.

## Verification

Automated CI can build the APK and run pure Kotlin tests plus an emulator
smoke test. The emulator does not have root, LSPosed or Samsung One UI, so it
cannot prove real System UI rendering. A rooted physical-device test must
confirm heads-up and shade appearance, expansion, dismissal, remote input,
action buttons, grouping, and crash-free System UI operation before this
adapter can be called compatible on that device.

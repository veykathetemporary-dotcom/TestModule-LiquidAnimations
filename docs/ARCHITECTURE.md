# Architecture

## Decision

One APK that is both the settings app and an LSPosed module. Visual changes happen inside the process that draws them (System UI, later One UI Home) through method hooks in memory. No system file or partition is modified.

```
FLUID UI app ── settings, previews, notification listener, root commands
     │ shared engine (engine/): liquid physics + AGSL renderer
     ▼
LSPosed module ── System UI: notifications, Edge Glow, Now Bar
               └─ One UI Home: icon presets, app-open animation
```

The preview and the future System UI version use the same engine, so the preview stays accurate.

## What needs which layer

| Feature | Standard Android | Root | SystemUI hook | Other hook | Notes |
| --- | --- | --- | --- | --- | --- |
| Settings, previews | yes | | | | |
| Reading notifications | yes | | | | Android may hide one-time codes from listeners |
| Wallpaper colours | yes | | | | |
| Pop-up over other apps | partly | | **preferred** | | An overlay cannot replace the system pop-up |
| Live blur behind our own surfaces | partly | | yes | | Device can switch blur off (e.g. power saving) |
| Edge Glow on app launch | partly | | yes | | |
| Now Bar | | | yes | | Samsung-specific; class names unknown until the report |
| Icon presets on the home screen | | | | One UI Home | An ordinary app cannot restyle other icons |
| Widget glass | partly | | | One UI Home | Widgets cannot blur their own background |
| Framework (system_server) | | | | avoided | Highest bootloop risk, not needed so far |

## Root and compatibility

- The app talks to root only through `su`, so KernelSU (and forks), Magisk and APatch look the same to it. Commands are fixed constants in `RootShell`.
- Hooks need LSPosed (the maintained "Vector" fork), which needs Zygisk (Zygisk Next on KernelSU/APatch).
- On a Galaxy S25 with a locked bootloader, root is temporary and is lost on reboot. Restart System UI or soft reboot to load the module.
- System UI differs between phones and One UI versions. Real hooks are written from the on-device report, look classes up defensively, and do nothing if something is missing.

## Safety gates before the first visual hook

1. An off switch inside the app that the hook checks before doing anything.
2. A crash counter: if System UI restarts repeatedly, the hook disables itself.
3. The original notification stays in place if ours fails, so nothing is lost and it stays clickable.

Version 0.1.0 changes nothing in System UI, so these are not needed yet.

## Build order

1. Foundation, liquid preview, System UI report (0.1.0)
2. Live notification animation in System UI, with the safety gates
3. Icon presets (One UI Home)
4. Edge Glow, Now Bar, widgets
5. Integration and testing

Icons come after notifications here because the notification engine and the System UI report unlock the most.

## Testing

GitHub builds the APK, runs unit tests, and on an Android 15 emulator sends a real notification and screenshots the app. The emulator has no root, LSPosed or Samsung System UI: those parts can only be tested on a phone.

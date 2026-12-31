# DualKit

DualKit is a free, open-source Android app for dual-screen handhelds. It combines a lower-screen app switcher, keyboard, trackpad, pointer and per-screen controls. The first hardware target is the Retroid Pocket Duo Lite Plus on Android 16. Support for other devices is experimental.

## Add DualKit controls to your Android app

[Download the Android library](https://github.com/DeathKhan/DualKit/releases/download/talk-v0.1.0/dualkit-talk-0.1.0.aar) · [Quickstart and API](docs/dualkit-talk.md) · [Runnable stopwatch](talk-sample/src/main/java/org/dualkit/sample/StopwatchActivity.java)

DualKit Talk lets a foreground app put two controls on the lower keyboard or trackpad and learn which display the panel occupies. Apps with a companion screen can also offer one- and two-screen layouts in the switcher. The library handles discovery, registration and teardown. Your app keeps its normal controls and needs no root permission.

## First run

1. Install [DualKit 0.1.37](https://github.com/DeathKhan/DualKit/releases/tag/v0.1.37) or build and sign the APK below. Keep an alternative Android keyboard enabled for recovery.
2. Open **DualKit → Setup**. In landscape, choose sections on the left and edit settings on the right. Allow display over apps and enable DualKit in Android Accessibility for edge gestures and volume buttons.
3. Pick one connection. On a rooted device tap **Connect with Magisk** and grant DualKit access in Magisk → Superuser. Otherwise install Shizuku, start it with wireless debugging, then return to Setup and tap **Connect with Shizuku**. Shizuku is experimental and may need restarting after a reboot.
4. For typing and trackpad input, enable the DualKit keyboard and select it in Setup. Dictation uses the voice input service selected on the device.
5. Controls are grouped by task. Find the system theme in Displays, the pointer in Controllers and movement animations in Multitasking. Open Backups from the main list. The info button beside Search opens About and Diagnostics.

The app uses Android's selected Home application. No specific launcher is required. Screen movement requires a firmware that exposes separate displays and accepts task transfers. Mirrored displays do not qualify. The production keyboard checks for a single secure built-in secondary panel. The test variant additionally accepts an emulator overlay.

Search for **Shizuku** or **Magisk** to see that connection’s status. Tap the result to highlight it in Setup. Green means active, amber means action is needed, and gray means optional or inactive. Each status includes a text label.

## Daily controls

- Use the D-pad in settings and the app switcher. Up and Down move between rows. Right enters a section, Left returns to the sidebar, A selects and B goes back. In the switcher, use Left and Right to choose a row action.
- Swipe up from the bottom edge to see open windows. Tap an app’s name or icon to raise that task on its existing display. On a compatible app, choose **Use top only** to free the lower screen, or **Use both screens** to bring the companion back. The previous lower app stays open in the background. Background windows are labeled Bring to front. Only the visible full-screen top task can be an automatic swap partner. Home, temporary switcher windows, picture-in-picture players and other users’ tasks are excluded. Swipe up a second time for the lower app drawer. Close it with X, Back, or a downward swipe from the top of the app list to reveal the previous window. Drag the handle sideways to reposition it. Move a task up to swap it with the visible upper task. The close button targets the selected task.
- In App preferences, YouTube’s Landscape layout uses tablet sizing for the YouTube window only. Tap “more” under the video to open the description beside it. Turning off Landscape layout restores Android’s default sizing.
- Choose Keyboard, Trackpad, or both at the top left of the switcher. The same three icons switch modes inside the panel. In combined mode, start below the keys and keep sliding anywhere over the keyboard to move the pointer. Lift and tap a key to type. In combined mode, slide two fingers up or down together on the keys to scroll. Two stationary taps still type. The touch surface replaces the arrow row and click buttons. Use a tap for left click or a two-finger tap for right click. The lower panel keeps its position as you switch apps. If another app covers it with a second window, DualKit can bring the controls forward when Android allows overlays. It stays open across text fields and app changes. Use X or the keyboard’s hide gesture to close it. Locking hides the panel. Unlocking brings back the same mode on the same lower display. Closing the panel, disconnecting that display or restarting DualKit clears this choice. A keyboard opened automatically follows the text field. Slide one finger slowly for precision or quickly to cross the screen. Scroll with two fingers. Flick to coast, then touch the pad to stop without clicking. The display button switches between pinning below and following the editor.
- Slide along a screen's top edge to adjust brightness. A quick swipe toward 100% or minimum still shows the meter when you are already there. Reverse direction at either limit to adjust immediately. Tap the meter to link or separate the displays. Volume follows solo speaker playback on supported Retroid firmware. When both play, touch the desired display before adjusting the rocker. With a voice chat and media on opposite screens, the call meter is labeled Call. Wired, USB and Bluetooth headphones use the current output’s levels. DualKit never copies speaker levels to headphones. Cellular calls, mixed outputs and unsupported routes keep Android’s controls.
- Turn off Retroid V Mouse before using the controller pointer. Hold L3 and R3 for three seconds. Move through the hinge or press Y to change displays.
- In Controllers, enable the root filter before adjusting hardware response. Center the sticks and release triggers while applying changes. The filter matches the Retroid controller identity and validates its axes. Calibration can be cancelled. Disable tuning to return to stock.
- Set individual screen, rotation, keyboard and brightness preferences under App preferences. Screen placement is attempted once per detected task. Android and individual apps can refuse moves or rotation.

## Permissions and recovery

Standard Android access supports the keyboard, input display and settings. The switcher, pointer injection, rotation controls and per-panel brightness require elevated task access. The ARM64 Magisk route starts a task helper with shell privileges. The optional Retroid filter runs separately with root. True-black Android surfaces also require root. No ROM changes or separate DualKit downloads are needed. The app requests no Internet, contact or microphone permission. The source link opens in a browser.

Backups on the main screen contain display, gesture and per-app choices. They exclude learned words, controller calibration, root grants and personal credentials. Review the device summary before sharing diagnostics.

Before uninstalling, turn off the controller filter and system theme, disable dual-screen controls in Setup, select a different input method, then revoke accessibility, overlay and elevated access. A reboot stops any remaining processes. The root helper directory is /data/adb/dualkit. This build uses the Android boot receiver after first unlock.

## Build and test

Use Linux, JDK 21, g++, Android platforms 36 and 37, build tools 36, the SDK platform tools and NDK 28.2.13676358. Set ANDROID_HOME and JAVA_HOME and put the JDK and Android build tools on PATH.

- Run `./tests/host` for switcher eligibility, Shizuku permission and connection handling, backup validation, app overrides, startup coordination, controller, pointer, brightness and audio policy tests.
- The host tests exercise the production Shizuku service handshake against Android test doubles. Real Shizuku pairing, authorization and service startup require a device with Shizuku installed.
- Run `./build-kit Nouserlib` for production. This compiles the native helpers, builds a compile-only Android listener stub and invokes Gradle. Sign the resulting APK with apksigner. The optional `./sign-kit` uses release.jks and storepass in DUALKIT_KEYS, defaulting to ~/.android/dualkit. Keep both files private.
- Run `./build-kit` for an emulator build. The UI test harness expects a disposable Android 16 AVD named DuoSwipe on emulator-5584 with a 1920×1080 primary display. Run `tests/prepare`, then `tests/settings-ui`, `tests/keyboard-pad`, `tests/quick-controls`, `tests/swap` and `tests/settings-gesture`. These change the test keyboard, accessibility settings and display configuration. The harness uses adb shell for the privileged endpoint. It does not test Shizuku.
- On hardware, check both panels through sleep, reboot, active media, competing audio, wired and Bluetooth routes, controller gameplay, permission loss and manual recovery. Reject a device profile if a transfer loses task identity or calibration fails to return to stock.

## Source and licensing

DualKit uses GPLv3. The keyboard is derived from HeliBoard 4.2, upstream commit 0c60dffb03a4e2e7a37cb82210f5299f93c03979, with AOSP LatinIME and OpenBoard ancestry. See HeliBoard.md, LICENSE, LICENSE-Apache-2.0, LICENSE-CC-BY-SA-4.0 and the dictionary notices under app/src/main/assets.

The [Talk SDK](talk), [stopwatch sample](talk-sample), [Talk documentation](docs/dualkit-talk.md) and [example client](examples/PanelClient.java) are available separately under [Apache 2.0](LICENSE-Apache-2.0). The keyboard and Android host remain under GPLv3 with the third-party notices above.

Precompiled language dictionaries are omitted from the public source tree. Word suggestions may be limited without an installed dictionary. Keep local dictionary files and signing keys outside contributions.

## Contributing

Run `./tests/host` and build from source before opening a pull request. For device-specific changes, describe the device, Android version, display layout, access method and what happens after sleep and wake. Remove personal information from logs and screenshots.

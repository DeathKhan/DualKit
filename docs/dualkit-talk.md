<!-- SPDX-License-Identifier: Apache-2.0 -->

# DualKit Talk for Android

Put playback, search or fullscreen controls on the lower keyboard or trackpad. An app with a companion display can also let the user switch layouts from the lower app switcher. Both features use [Panel Actions v1](panel-actions-v1.md).

[Download the AAR](https://github.com/DeathKhan/DualKit/releases/download/talk-v0.1.0/dualkit-talk-0.1.0.aar) · [Run the sample](#run-the-sample) · [API reference](#api-reference)

## Add to an app

Use minSdk 29 or later and compileSdk 36 or later. Save the AAR under `app/libs/`. Add this dependency in your app's `build.gradle.kts`.

```kotlin
dependencies {
    implementation(files("libs/dualkit-talk-0.1.0.aar"))
}
```

The library includes the package visibility query. No extra permissions, root, network access or manual service binding are required in the client.

### Add a search button

In an activity with a searchable screen, call `attach` once during `onCreate`. This example invokes Android's search callback. Substitute the same handler your own search button uses.

```kotlin
import android.app.Activity
import android.os.Bundle
import org.dualkit.talk.DualKitTalk
import org.dualkit.talk.DualKitTalk.Action

class LibraryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DualKitTalk.attach(this, { onSearchRequested() }, Action.SEARCH)
    }
}
```

Callbacks run on the main thread. The activity retains the registration and the library handles resume, pause, keyboard changes and destruction. Keep the return value if the available actions change. Compose apps should attach in the activity once, outside recomposition.

### Respond to the display and update buttons

A player can use its existing playback and fullscreen handlers. Here `player` and `companion` stand for your app's own components.

```kotlin
val talk = DualKitTalk.attach(this, object : DualKitTalk.Listener {
    override fun onAction(action: Action) {
        when (action) {
            Action.PLAY_PAUSE -> player.togglePlayback()
            Action.FULLSCREEN -> player.enterFullscreen()
            Action.EXIT_FULLSCREEN -> player.exitFullscreen()
            else -> Unit
        }
    }

    override fun onPanel(state: DualKitTalk.State, displayId: Int) {
        companion.setReservedDisplay(displayId)
    }
}, Action.PLAY_PAUSE, Action.FULLSCREEN)

player.onFullscreenChanged { full ->
    talk.setActions(Action.PLAY_PAUSE,
        if (full) Action.EXIT_FULLSCREEN else Action.FULLSCREEN)
}
```

Only hide your own optional presentation on the reported display. On release, recheck that the display still exists and the user wants your presentation there. A panel update never requests playback or a focus change.

### Let the user choose one or both screens

Build Talk 0.2.0 with `./gradlew :talk:sdk` for this API. The packaged 0.1.0 download above supports keyboard actions and panel notifications. DualKit 0.1.36 adds the two switcher buttons.

Register the secondary display your activity can actually use, including when the activity starts on the top screen alone. Here `companion` represents your app’s own layout and display selection.

```kotlin
val talk = DualKitTalk.attach(this, object : DualKitTalk.Listener {
    override fun onAction(action: DualKitTalk.Action) {}
    override fun onPanel(state: DualKitTalk.State, displayId: Int) {
        companion.setReservedDisplay(displayId)
    }
    override fun onCompanionModeRequested(mode: DualKitTalk.CompanionMode, displayId: Int) {
        companion.setLayout(mode, displayId)
    }
})
companion.onLayoutChanged { mode, displayId -> talk.setCompanionMode(mode, displayId) }
talk.setCompanionMode(companion.mode, companion.displayId)
```

Report the user’s selected layout, `TOP_ONLY` or `BOTH_SCREENS`. Yield while another app occupies the panel. DualKit offers **Use top only** while both screens are in use and **Use both screens** when the lower display is free or another app is using it. On that explicit request, DualKit can return the lower app to the background. Keep navigation, selections and playback in the original activity. Call `setCompanionMode(UNAVAILABLE, -1)` when the display disconnects or this activity stops offering two layouts.

## Run the sample

From this repository with JDK 21, Android SDK 36 and a connected Android 11+ device, run the following commands. The sample builds independently of DualKit's native helpers.

```sh
./gradlew :talk-sample:installDebug
adb shell am start --display 0 -n org.dualkit.sample/.StopwatchActivity
```

1. Without a compatible host, start and pause the timer using the on-screen buttons.
2. For lower controls, select DualKit as the active keyboard, connect its task observer in Setup and open the keyboard or trackpad from the lower switcher. Keep Talk Stopwatch on the primary screen.
3. Tap Play/Pause below. The timer above starts. Tap Fullscreen and watch that button change to Exit fullscreen. Tap again to restore the system bars.
4. Switch apps. The stopwatch actions should disappear. Return and confirm that the timer kept its state.

[Read the complete Java activity](../talk-sample/src/main/java/org/dualkit/sample/StopwatchActivity.java) or [inspect the client](../talk/src/main/java/org/dualkit/talk/DualKitTalk.java).

## API reference

| Method | Behavior |
| --- | --- |
| `DualKitTalk.attach(activity, listener, actions...)` | Call once in onCreate. Returns a client. Omit actions to observe panel state only. |
| `talk.setActions(actions...)` | Replace the list in priority order. Zero clears the buttons, duplicates collapse and more than two throws. |
| `talk.setCompanionMode(mode, displayId)` | Offer both layouts for the selected secondary display, or withdraw the offer with UNAVAILABLE. Independent of keyboard action slots. |
| `Listener.onCompanionModeRequested(mode, displayId)` | Apply an explicit switcher choice on this display. Report the selected layout back to the host. |
| `talk.setCompanionPanel(enabled)` | Offer to restore a layout-only companion when another app occupies its display. |
| `talk.close()` | Permanently detach early. Automatic at activity destruction. |
| `Listener.onAction(action)` | Handle the offered action using the same checks as your own UI. |
| `Listener.onPanel(state, displayId)` | Optional. VISIBLE reports the occupied display. All other states report -1. |

All public calls use the main thread. Available actions are `FULLSCREEN`, `EXIT_FULLSCREEN`, `PLAY_PAUSE` and `SEARCH`. The host owns placement, accessibility labels, icons and how many fit. Keep essential controls in your app.

| State | What to check |
| --- | --- |
| UNAVAILABLE | The selected keyboard lacks a compatible service or binding failed. Local controls still work. |
| WAITING | Awaiting a host reply. If persistent, check primary-screen focus and DualKit's Magisk or Shizuku connection. |
| HIDDEN | The host replied. Open the lower panel to see actions. |
| VISIBLE | The panel occupies the returned display ID. Do not hardcode a display number. |

The current host tracks one registration per UID on the primary display. Elect one publisher if your app has multiple resumed windows. It does not provide custom icons, arbitrary commands, device control or a way to claim a display. Treat the selected keyboard as an external caller and keep sensitive operations behind your own confirmation.

## Build and licensing

Run `./gradlew :talk:assembleRelease :talk:lintRelease :talk:sdk`. The AAR is in `talk/build/outputs/aar/` and the source bundle is in `talk/build/sdk/`. The SDK, sample and Talk documentation use [Apache 2.0](../LICENSE-Apache-2.0). The DualKit host is GPLv3. [Future proposals](talk-roadmap.md) are separate from this API.

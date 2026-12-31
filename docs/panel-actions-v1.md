<!-- SPDX-License-Identifier: Apache-2.0 -->

# DualKit Talk — Panel Actions v1

Wire reference for host authors. App developers can use the [Android SDK](dualkit-talk.md) directly. Any Android app can be a client. Any selected input method can host the panel. There is no app allowlist, vendor SDK, network dependency or root requirement in the wire protocol. A host needs a reliable local way to determine the foreground owner. DualKit currently uses its task service for that check.

## Discovery and transport

Add this declaration inside the client manifest's queries element.

```xml
<intent><action android:name="org.dualkit.action.PANEL_V1" /></intent>
```

Read Settings.Secure.DEFAULT_INPUT_METHOD and parse it with ComponentName.unflattenFromString. Bind an Intent with the action above, restricted with setPackage to that component's package. Use BIND_AUTO_CREATE while the participating activity is active. A host exports a bound service matching that action. Its onBind returns a Messenger binder. No service, failed binding or unsupported version must leave the app fully usable. Do not launch a store, show a permission prompt or silently switch keyboards.

## Messages

Actions, screen IDs and layout modes are integers. A registration may include the two optional integer Bundle fields described below.

| what | Direction | arg1 | arg2 | replyTo |
| --- | --- | --- | --- | --- |
| 1 Register or replace | Client to host | First action | Second action | Client Messenger |
| 2 Unregister | Client to host | Ignored | Ignored | Same client Messenger |
| 3 Panel state | Host to client | Occupied secondary display ID or -1 when released | 0 | Empty |
| 4 Invoke | Host to client | Advertised action ID | 0 | Empty |
| 5 Request companion layout | Host to client | Requested mode (1 or 2) | Registered secondary display ID | Empty |

A client may register 0, 0 to receive layout updates only. Send a replacement registration to change the controls. The host reports the current display on registration or foreground acquisition and again on changes. An app should yield its secondary presentation on that display without moving focus. Reconcile against the latest state on resume. The host owns button placement, accessibility labels, localization and icons.

| Action | Meaning |
| --- | --- |
| 0 | Empty |
| 1 | Toggle fullscreen |
| 2 | Play or pause |
| 3 | Search |
| 4 | Exit fullscreen |

Unknown actions and messages are ignored. Show a duplicate action once. The host may omit actions when space is limited. Applications keep their own controls available. The provider decides what an action means in its current window. For example, DroidDeck routes action 1 to the focused desktop window with F11. It does not claim to know every Linux window's fullscreen state.

## Ownership and teardown

Use Message.sendingUid supplied by Android. Never trust a package name supplied by a client. Accept at most one current registration per UID. A stale unregister or death notification cannot clear a newer registration. Only show actions and send state to the active foreground owner. Drop clicks while locked or when ownership is uncertain. Validate the current action and window at both ends. Release callbacks on binder death, remove controls when the owner changes, unregister before unbinding and discard stale responses. Never transmit editor contents, input events or a running apps list.

Incompatible changes require a new discovery action. New action IDs may be added without changing v1. Test dismissal, lock and unlock, a background client, replacing controls, process death, an unsupported IME and a disconnected secondary display before shipping.

## Low-level alternative

[PanelClient.java](../examples/PanelClient.java) needs only the Android SDK. Keep one instance per participating foreground activity. In a media player, the callbacks could be implemented like this.

```java
PanelClient panel = new PanelClient(this, this::setReservedDisplay, action -> {
    if (action == PanelClient.FULLSCREEN) toggleFullscreen();
    if (action == PanelClient.PLAY_PAUSE) togglePlayback();
});
```

Call `panel.show(PanelClient.FULLSCREEN, PanelClient.PLAY_PAUSE)` on resume and `panel.close()` on pause. For a launcher, use `panel.show(0, 0)` to request layout updates alone. To publish a state change, call show again with the new actions. Keep all calls on the main thread.

## Restoring a companion display

An activity that draws its own lower panel can call `talk.setCompanionPanel(true)` while that feature is active. Turn it off for single-screen mode. Register without keyboard actions. A layout-only registration with slot values (0, -1) opts in. Older hosts ignore the unknown slot and still report occupancy.

When the registered foreground app yields to a lower task, the switcher can offer to restore both screens. A tap backgrounds the lower task and returns focus to the upper app. The client waits for the normal panel-hidden callback before presenting again.

## Choosing a display layout

An app that can switch layouts at runtime includes `companionMode` (1 for top only, 2 for both screens) and `companionDisplay` (a positive secondary display ID) in its registration Bundle. The mode is the app’s selected layout, including while its panel is temporarily covered. Omitting the fields withdraws the offer. Ignore unknown modes or an invalid or mismatched display. Keyboard action slots stay available.

For the foreground app, show **Use top only** while its companion is visible and **Use both screens** when the panel is available or has been yielded. These actions keep the main activity on the primary display. On an explicit restore, background the displaced task and release any host-owned input surface on that display. Send message 5 with the desired layout and the same display ID. The client validates the live display, applies the choice and reports the selected layout in its registration. Occupancy messages still determine when it can present safely. Clients and hosts that only implement earlier v1 messages continue to interoperate.

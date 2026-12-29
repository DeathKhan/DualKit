<!-- SPDX-License-Identifier: Apache-2.0 -->

# DualKit Talk

DualKit Talk is a proposed local Android interoperability standard. An app describes what the user can do. The host arranges controls, respects the user's choice of screen and reports which surface it occupies. The app keeps its state and executes its own commands. The first profile, [Panel Actions v1](panel-actions-v1.md), is implemented in DualKit and the DroidDeck lab build. It is an independent draft.

## Integrate today

1. Keep a complete single-screen experience. Bind only to the selected keyboard's panel service while the activity participates. Use the [Android SDK example](../examples/PanelClient.java) and the manifest query in the wire specification.
2. Offer up to two actions in priority order. Use zeroes if you only want occupancy updates. The host supplies the icons and labels and may show fewer controls. Keep essential actions reachable in your app.
3. When the panel occupies a display, withdraw your own optional presentation there. Keep the main window focused and preserve selection, scroll and unsaved work. A release clears that reservation. Recheck availability and user preference before restoring anything. Never evict another app.
4. Check focus and action availability again on invocation. A fullscreen toggle goes to the current window. A panel appearing, reconnecting or unlocking must never trigger a toggle. Restore UI separately from media playback.
5. Unregister on pause, discard stale callbacks and republish current state on return. On service loss fall back to the app's own controls. Never require a specific keyboard to use the app.

The current host verifies the primary foreground UID through DualKit's privileged task observer. Clients need no root. One registration per UID cannot distinguish two windows of the same app. Elect one publisher in that case. The wire carries only action IDs and panel display state. It provides no permission to inject input, read text, move tasks or inspect other apps.

## Examples

| App | Available in v1 | Possible future profile |
| --- | --- | --- |
| Launcher | Yield a companion view when the keyboard appears | Restore the selected item after the user swaps screens |
| Desktop | Offer fullscreen for the focused guest | Report the actual window state and offer explicit enter or exit |
| Video | Offer play/pause and exit fullscreen | Route controls to a user-selected media session |
| Dual-screen game | Observe panel occupancy and keep a single-screen fallback | Request a touch surface for gameplay and negotiate conflicts with typing |
| Editor | Offer search | Offer a tool palette beside a pinned keyboard |

## Proposed next profiles

These are design targets. No v1 client should send new message formats.

- **Capabilities.** Discover a separate versioned endpoint. Negotiate each profile independently and return an initial snapshot plus change events. Fall back to v1 or native controls. Never reinterpret a published ID.
- **Surfaces.** Describe content, companion, input and presentation roles with current bounds, safe areas, touch and pointer support. Treat display IDs as temporary. A docked monitor, a clamshell and a spanned foldable have different geometry. Use Android [connected displays](https://developer.android.com/develop/adaptive-apps/guides/support-connected-displays) for independent displays and [folding features](https://developer.android.com/develop/ui/compose/layouts/adaptive/foldables/learn-about-foldables) for hinge and occlusion within a window. Recompute on resize, rotation, folding or disconnect.
- **Ownership.** Scope requests to a verified window and a short-lived session. Bind grants to caller identity and a surface generation. User pinning takes precedence over an app request. Offer grant, denial and revocation. If two apps are visible, target the one the user chose. If ownership is ambiguous, withhold the control.
- **Actions.** Publish enabled and selected state, priority and accessible fallback labels. Prefer explicit enter and exit when the app can report state. Match results to request IDs, deduplicate within a session and expire pending requests on lock. Never retry a toggle automatically. Extensions need a namespace and a typed schema. Do not accept arbitrary intents, scripts or key sequences.
- **Continuity.** On lock, suppress controls and input. On return, verify identity, take a fresh snapshot and restore only still-valid reservations. Preserve an explicit pause. For swaps or unplugging, preserve the user's work and provide a reachable fallback. Use events while connected and release resources on binder death.

Before promoting a profile, test it with two independent apps and a fallback host. Cover focus handoff, two windows from one UID, lock during a command, process death, keyboard replacement, a pinned panel, display removal and reconnection with a new ID. Verify that no stale click fires and every essential action remains reachable without Talk.

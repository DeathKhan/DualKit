// SPDX-License-Identifier: Apache-2.0
package org.dualkit.sample;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.dualkit.talk.DualKitTalk;
import static org.dualkit.talk.DualKitTalk.Action.*;

public final class StopwatchActivity extends Activity {
    private Chronometer clock;
    private TextView status;
    private Button play, expand;
    private DualKitTalk talk;
    private long elapsed;
    private boolean running, fullscreen;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.rgb(12, 16, 19));
        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(Color.rgb(167, 203, 210));
        status.setTextSize(16);
        root.addView(status);
        clock = new Chronometer(this);
        clock.setGravity(Gravity.CENTER);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(72);
        root.addView(clock);
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        play = new Button(this);
        play.setOnClickListener(v -> toggle());
        controls.addView(play);
        expand = new Button(this);
        expand.setOnClickListener(v -> fullscreen(!fullscreen));
        controls.addView(expand);
        root.addView(controls);
        setContentView(root);
        if (saved != null) {
            elapsed = saved.getLong("elapsed");
            running = saved.getBoolean("running");
            fullscreen = saved.getBoolean("fullscreen");
        }
        clock.setBase(running ? saved.getLong("base") : SystemClock.elapsedRealtime() - elapsed);
        if (running) clock.start();
        play.setText(running ? "Pause" : "Start");

        talk = DualKitTalk.attach(this, new DualKitTalk.Listener() {
            @Override public void onAction(DualKitTalk.Action action) {
                switch (action) {
                    case PLAY_PAUSE: toggle(); break;
                    case FULLSCREEN: fullscreen(true); break;
                    case EXIT_FULLSCREEN: fullscreen(false); break;
                    default: break;
                }
            }
            @Override public void onPanel(DualKitTalk.State state, int displayId) {
                switch (state) {
                    case VISIBLE: status.setText("Controls on display " + displayId); break;
                    case HIDDEN: status.setText("Open the lower keyboard to use its controls"); break;
                    case WAITING: status.setText("Waiting for DualKit to recognize this app"); break;
                    case UNAVAILABLE: status.setText("Use the buttons below or select a Talk keyboard"); break;
                }
            }
        }, PLAY_PAUSE, FULLSCREEN);
        fullscreen(fullscreen);
    }

    private void toggle() {
        if (running) {
            elapsed = SystemClock.elapsedRealtime() - clock.getBase();
            clock.stop();
        } else {
            clock.setBase(SystemClock.elapsedRealtime() - elapsed);
            clock.start();
        }
        running = !running;
        play.setText(running ? "Pause" : "Start");
    }

    private void fullscreen(boolean enabled) {
        fullscreen = enabled;
        WindowInsetsController bars = getWindow().getInsetsController();
        if (enabled) bars.hide(WindowInsets.Type.systemBars());
        else bars.show(WindowInsets.Type.systemBars());
        expand.setText(enabled ? "Exit fullscreen" : "Fullscreen");
        talk.setActions(PLAY_PAUSE, enabled ? EXIT_FULLSCREEN : FULLSCREEN);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("base", clock.getBase());
        out.putLong("elapsed", elapsed);
        out.putBoolean("running", running);
        out.putBoolean("fullscreen", fullscreen);
    }
}

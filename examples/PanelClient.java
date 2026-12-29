// SPDX-License-Identifier: Apache-2.0
package example.panel;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.*;
import android.provider.Settings;
import java.util.function.IntConsumer;

/** One client per foreground activity. Call all methods on the main thread. */
public final class PanelClient implements ServiceConnection, AutoCloseable {
    public static final int NONE=0, FULLSCREEN=1, PLAY_PAUSE=2, SEARCH=3, EXIT_FULLSCREEN=4;
    private static final int REGISTER=1, UNREGISTER=2, PANEL=3, CLICK=4;
    private final Activity host;
    private final IntConsumer displayChanged, invoke;
    private Messenger remote, callback;
    private int first, second;
    private boolean bound;

    public PanelClient(Activity host, IntConsumer displayChanged, IntConsumer invoke) {
        this.host=host;
        this.displayChanged=displayChanged;
        this.invoke=invoke;
    }

    public void show(int primary, int secondary) {
        first=primary;
        second=secondary;
        if (bound) {
            send(REGISTER);
            return;
        }
        String ime=Settings.Secure.getString(host.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName name=ime==null ? null : ComponentName.unflattenFromString(ime);
        if (name==null) return;
        Intent intent=new Intent("org.dualkit.action.PANEL_V1").setPackage(name.getPackageName());
        try {
            bound=host.bindService(intent,this,Context.BIND_AUTO_CREATE);
            if (!bound) host.unbindService(this);
        } catch (SecurityException | IllegalArgumentException unavailable) {
            bound=false;
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!bound) return;
        Messenger channel=new Messenger(binder);
        remote=channel;
        callback=new Messenger(new Handler(Looper.getMainLooper(), m -> {
            if (remote!=channel) return true;
            if (m.what==PANEL) displayChanged.accept(m.arg1);
            if (m.what==CLICK && m.arg1!=NONE && (m.arg1==first || m.arg1==second)
                    && host.hasWindowFocus() && !host.isFinishing()) invoke.accept(m.arg1);
            return true;
        }));
        send(REGISTER);
    }

    private void send(int what) {
        if (remote==null) return;
        Message request=Message.obtain(null,what,first,second);
        request.replyTo=callback;
        try { remote.send(request); }
        catch (RemoteException disconnected) { onServiceDisconnected(null); }
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        remote=callback=null;
        displayChanged.accept(-1);
    }

    @Override public void onBindingDied(ComponentName name) {
        if (!bound) return;
        close();
        displayChanged.accept(-1);
        show(first,second);
    }

    @Override public void close() {
        if (!bound) return;
        bound=false;
        send(UNREGISTER);
        remote=callback=null;
        host.unbindService(this);
    }
}

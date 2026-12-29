package org.duo.lower;
import android.os.Binder;
final class Tasks extends Binder {
    final int uid,screen;
    Tasks(int uid,int screen){this.uid=uid;this.screen=screen;}
}

package org.duo.lower;

/** One repeat stream for the physical rocker. Android may also send repeat downs. */
final class VolumeHold {
    static final int DELAY=350, INTERVAL=90;
    int direction,expected;
    private long due;
    void cancel(){direction=expected=0;due=0;}
    void start(int step,int result,long now){
        cancel();
        direction=step;
        schedule(result,now+DELAY);
    }
    void release(int step){if(direction==step)cancel();}
    private void schedule(int result,long next){
        int level=result%100;
        if(result==0 || (direction>0?level>=15:level<=0)){cancel();return;}
        expected=result;
        due=next;
    }
    boolean ready(long now){
        // Never catch up on missed steps after the UI stalls or the device wakes.
        if(now>due+250)cancel();
        return direction!=0&&now>=due;
    }
    void advanced(int result,long now){
        if(direction==0||result!=expected+direction){cancel();return;}
        schedule(result,now+INTERVAL);
    }
}

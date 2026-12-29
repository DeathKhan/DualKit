package org.duo.lower;

/** In-memory intent only. Never carry an editor, view or key state through a lock. */
final class PanelResume {
    private int screen=-1;
    private String mode;
    private boolean paused;

    void opened(int display,String choice){
        if(display<=0||!("keys".equals(choice)||"pad".equals(choice)||"both".equals(choice)))return;
        screen=display;
        mode=choice;
        paused=false;
    }
    void clear(){screen=-1;mode=null;paused=false;}
    void sleep(){paused=mode!=null;}
    boolean pending(){return paused;}
    String take(int display,boolean unlocked,boolean ready){
        if(!paused||!unlocked||!ready)return null;
        String result=screen==display?mode:null;
        clear();
        return result;
    }
}

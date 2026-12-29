package org.duo.keyboard;

/** Tracks user intent separately from Android's editor and IME window lifecycle. */
final class ManualPanel {
    private int display=-1;
    private String mode="keys";
    boolean open(){return display>0;}
    void start(int lower){display=lower;mode=open()?"pad":"keys";}
    boolean retain(int lower){return open()&&display==lower;}
    void select(String choice){mode=open()?choice:"keys";}
    boolean wantsPad(){return !"keys".equals(mode);}
    boolean combined(){return "both".equals(mode); }
    void clear(){display=-1;mode="keys";}

    // Android can replace the IME when focus moves between displays. Only pass
    // the panel choice across that brief gap, never a view or an editor.
    static final class Handoff {
        private int target=-1;
        private String mode="keys";
        private long until;
        void save(ManualPanel source,long now){
            target=source.display;
            mode=source.mode;
            until=now+2500;
        }
        String take(int lower,long now){
            boolean valid=target>0&&target==lower&&now<until;
            target=-1;
            return valid?mode:null;
        }
    }
}

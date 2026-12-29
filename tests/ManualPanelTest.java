package org.duo.keyboard;

public class ManualPanelTest {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        ManualPanel panel=new ManualPanel();
        panel.select("pad");
        check(!panel.retain(2)&&!panel.wantsPad(),"automatic keyboard follows its editor");
        panel.start(2);
        check(panel.retain(2)&&panel.wantsPad(),"manual trackpad survives editor changes");
        panel.select("keys");
        for(int i=0;i<3;i++)check(panel.retain(2)&&!panel.wantsPad(),"manual typing mode must persist");
        check(!panel.retain(0)&&!panel.retain(-1)&&!panel.retain(3),"lock, unplug or display replacement");
        ManualPanel.Handoff transfer=new ManualPanel.Handoff();
        transfer.save(panel,10);
        check("keys".equals(transfer.take(2,300)),"typing after IME replacement");
        check(transfer.take(2,301)==null,"handoff cannot replay");
        transfer.save(panel,10);
        check(transfer.take(2,4000)==null,"expired session");
        transfer.save(panel,10);
        check(transfer.take(3,30)==null,"different display");
        panel.select("both");
        check(panel.combined()&&panel.wantsPad(),"combined mode");
        transfer.save(panel,30);
        check("both".equals(transfer.take(2,90)),"combined mode survives IME replacement");
        panel.clear();
        check(!panel.open()&&!panel.retain(2),"dismissed session reopened");
        panel.start(2);
        check(panel.wantsPad(),"new switcher request starts in trackpad mode");
        panel.clear();
        check(!panel.wantsPad(),"dismissal releases trackpad");
        System.out.println("Manual keyboard lifetime, mode changes and dismissal passed");
    }
}

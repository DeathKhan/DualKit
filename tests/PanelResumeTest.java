package org.duo.lower;

public class PanelResumeTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        PanelResume state=new PanelResume();
        state.sleep();
        check(state.take(2,true,true)==null);
        for(String choice:new String[]{"keys","pad","both"}){
            state.opened(2,choice);
            check(!state.pending());
            state.sleep();state.sleep();
            check(state.pending());
            check(state.take(2,false,true)==null);
            check(state.take(2,true,false)==null);
            check(choice.equals(state.take(2,true,true)));
            check(state.take(2,true,true)==null);
        }
        state.opened(2,"pad");state.opened(2,"both");state.sleep();
        check("both".equals(state.take(2,true,true)));
        state.opened(2,"keys");state.clear();state.sleep();
        check(state.take(2,true,true)==null);
        state.opened(2,"pad");state.sleep();
        check(state.take(7,true,true)==null&&!state.pending());
        state.opened(2,"keys");state.sleep();state.clear();
        check(state.take(2,true,true)==null);
        System.out.println("Manual input resume, locked and missing displays, dismissal and duplicate wake events passed");
    }
}

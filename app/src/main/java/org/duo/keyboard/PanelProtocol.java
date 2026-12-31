// SPDX-License-Identifier: GPL-3.0-only
package org.duo.keyboard;

final class PanelProtocol {
    static final int REGISTER=1, UNREGISTER=2, PANEL=3, CLICK=4;
    static final int FULLSCREEN=1, PLAY_PAUSE=2, SEARCH=3, EXIT_FULLSCREEN=4;
    static boolean companion(int first,int second){return first==0&&second==-1;}
    static int occupied(int panel,int other,int first,int second){
        // Layout-only listeners also yield to ordinary apps. Keep action clients' IME semantics.
        return panel>0||first!=0||second!=0?panel:other;
    }
    static int supported(int action){
        return action>=FULLSCREEN&&action<=EXIT_FULLSCREEN?action:0;
    }
    static boolean authorized(int sender,int foreground){
        return sender>=10000&&sender==foreground;
    }
    static int second(int first,int next){
        return first==next?0:supported(next);
    }
}

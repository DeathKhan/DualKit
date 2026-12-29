// SPDX-License-Identifier: GPL-3.0-only
package org.duo.keyboard;

/** Only two fingers travelling vertically together can take a gesture away from typing. */
final class KeySwipe {
    enum Decision { WAIT, TYPE, SCROLL }
    static final int JOIN_MS=160, DECIDE_MS=220;
    static Decision decide(float dx1,float dy1,float dx2,float dy2,float slop){
        float travel=Math.min(Math.abs(dy1),Math.abs(dy2));
        float horizontal=Math.max(Math.abs(dx1),Math.abs(dx2));
        if(travel>=slop&&dy1*dy2>0&&horizontal<Math.abs(dy1+dy2)*.5f)
            return Decision.SCROLL;
        if(horizontal>2*slop||travel>=slop&&dy1*dy2<0)return Decision.TYPE;
        return Decision.WAIT;
    }
}

package org.duo.lower;

/** AudioSystem output masks from the Retroid firmware, not AudioDeviceInfo type IDs. */
final class VolumeRoute {
    static final int SPEAKER=2, WIRED_HEADSET=4, WIRED_HEADPHONE=8,
        SCO=16, SCO_HEADSET=32, A2DP=128, A2DP_HEADPHONES=256,
        USB_DEVICE=16384, USB_HEADSET=0x4000000, BLE_HEADSET=0x20000000;
    private static int family(int device){
        switch(device){
            case SPEAKER: return 1;
            case WIRED_HEADSET: case WIRED_HEADPHONE: return 2;
            case USB_DEVICE: case USB_HEADSET: return 3;
            case SCO: case SCO_HEADSET: case A2DP: case A2DP_HEADPHONES: case BLE_HEADSET: return 4;
            default: return 0;
        }
    }
    // Preserve the exact endpoints so a profile switch stops a held key.
    static long key(int music,int voice,boolean communication){
        int kind=family(music);
        if(kind==0 || communication && family(voice)!=kind)return 0;
        return ((long)music<<32) | (communication ? voice : 0);
    }
    static boolean transfer(long key){return key==((long)SPEAKER<<32);}
    static boolean repeat(long previous,long current){return previous!=0 && previous==current;}
}

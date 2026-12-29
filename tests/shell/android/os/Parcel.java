package android.os;
public class Parcel {
    public int screen;
    public Binder result;
    public int readInt(){return screen;}
    public void writeStrongBinder(Binder b){result=b;}
}

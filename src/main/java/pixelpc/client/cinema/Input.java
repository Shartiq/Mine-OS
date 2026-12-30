package pixelpc.client.cinema;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import pixelpc.cinema.CinemaMessage;

// Actions on the browser. The same form is used by the local window and by players who share the
// control over the network. Positions are fractions of the picture in 1/65535.
final class Input {
    static final int MOVE=0, PRESS=1, RELEASE=2, WHEEL=3, KEY_DOWN=4, KEY_UP=5, TYPE=6, OPEN=7, BACK=8, FORWARD=9, RELOAD=10, PLAY=11, SEEK=12, ZOOM=13, STOP=14;
    private Input() {}

    static int unit(double v) { return (int)Math.clamp(Math.round(v*65535),0,65535); }
    static double fraction(int v) { return (v&65535)/65535.0; }

    static Consumer<ByteBuf> simple(int op) { return b->b.writeByte(op); }
    static Consumer<ByteBuf> move(double x,double y) { return b->{ b.writeByte(MOVE); b.writeShort(unit(x)); b.writeShort(unit(y)); }; }
    static Consumer<ByteBuf> button(boolean down,int button,double x,double y) {
        return b->{ b.writeByte(down?PRESS:RELEASE); b.writeByte(button); b.writeShort(unit(x)); b.writeShort(unit(y)); };
    }
    static Consumer<ByteBuf> wheel(double x,double y,double amount,int modifiers) {
        return b->{ b.writeByte(WHEEL); b.writeShort(unit(x)); b.writeShort(unit(y)); b.writeFloat((float)amount); b.writeByte(modifiers); };
    }
    static Consumer<ByteBuf> key(boolean down,int key,int scancode,int modifiers) {
        return b->{ b.writeByte(down?KEY_DOWN:KEY_UP); b.writeInt(key); b.writeInt(scancode); b.writeByte(modifiers); };
    }
    static Consumer<ByteBuf> type(String text) { return b->{ b.writeByte(TYPE); CinemaMessage.text(b,text); }; }
    static Consumer<ByteBuf> open(String url) { return b->{ b.writeByte(OPEN); CinemaMessage.text(b,url); }; }
    static Consumer<ByteBuf> seek(int seconds) { return b->{ b.writeByte(SEEK); b.writeInt(seconds); }; }
    static Consumer<ByteBuf> zoom(int step) { return b->{ b.writeByte(ZOOM); b.writeByte(step); }; }
}

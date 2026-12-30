package pixelpc.client.cinema;

import net.minecraft.core.BlockPos;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.ProjectorEntity;
import pixelpc.cinema.ScreenArea;

// What one projector shows on this computer: the picture or a notice, and the power fade.
final class Screening {
    enum Notice { NONE, IDLE, PRIVATE, STARTING, HELD, CONNECTING, MODULE, FAILED, HIDDEN, FAR }

    ProjectorEntity projector;
    final BlockPos pos;
    private ScreenTexture texture;
    Notice notice=Notice.IDLE;
    float power;
    private long frame;
    boolean visible;
    long drawn;
    String ended="";
    long endedAt;

    Screening(ProjectorEntity projector) { this.projector=projector; pos=projector.getBlockPos().immutable(); power=projector.on()?1:0; }

    CinemaState state() { return projector.state(); }
    ScreenArea area() { return state().screen; }
    ScreenTexture texture() { return texture; }

    // Lamp, fan and beam go on when nobody looks at the cloth. False when this frame was done.
    boolean fade(long now) {
        if (now==frame) return false;
        float dt=frame==0?0:Math.min(.1f,(now-frame)/1e9f);
        frame=now;
        float target=projector.on()?1:0;
        // The lamp needs a moment to warm up and dies down faster.
        power=target>power?Math.min(1,power+dt/1.3f):Math.max(target,power-dt/.45f);
        return true;
    }
    // Once per rendered frame, from the world or from the window.
    void update(CinemaClient client,long now) {
        if (!fade(now)) return;
        if (power<=0) { notice=Notice.IDLE; return; }
        var state=state();
        var host=client.hostAt(pos);
        float light=state.brightness/100f;
        if (host!=null && host.opened()) {
            if (host.live()) {
                if (host.held()) { notice=Notice.HELD; return; }
                if (texture==null) texture=new ScreenTexture();
                notice=texture.show(host.surface,light)?Notice.NONE:Notice.CONNECTING;
            } else notice=host.phase()==HostShow.Phase.STARTING?Notice.STARTING:Notice.PRIVATE;
            return;
        }
        var viewer=client.viewer(state.stream);
        if (state.stream==0) { notice=Notice.IDLE; return; }
        if (client.prefs().hidden) { notice=Notice.HIDDEN; return; }
        if (state.paused) { notice=Notice.HELD; return; }
        if (viewer==null) { notice=Notice.CONNECTING; return; }
        if (!MediaRuntime.ready()) { notice=MediaRuntime.state()==MediaRuntime.State.FAILED?Notice.FAILED:Notice.MODULE; return; }
        // Only the nearest shows get a picture. An old one that stands still would look like a fault.
        if (viewer.crowded) { notice=Notice.FAR; return; }
        var picture=viewer.poll();
        if (picture!=null) {
            if (texture==null) texture=new ScreenTexture();
            texture.show(picture,light);
            picture.release();
        } else if (texture!=null) texture.light(light);
        notice=texture==null || !texture.ready() || viewer.waiting()?Notice.CONNECTING:Notice.NONE;
    }
    void see() { drawn=Clock.now(); }
    boolean seen() { return Clock.now()-drawn<4000; }
    // The page of this player, also while it is still private, for the control window.
    ScreenTexture preview(CinemaClient client) {
        var host=client.hostAt(pos);
        if (host!=null && host.opened()) {
            if (texture==null) texture=new ScreenTexture();
            return texture.show(host.surface,state().brightness/100f)?texture:null;
        }
        return notice==Notice.NONE?texture:null;
    }
    void close() { if (texture!=null) texture.discard(); texture=null; }
}

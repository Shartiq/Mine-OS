package pixelpc.client.cinema;

import java.util.List;
import net.minecraft.network.chat.Component;

// Texts that the screen shows instead of a picture.
final class Notices {
    private Notices() {}
    static String tr(String key,Object... args) { return Component.translatable("gui.pixelpc.cinema."+key,args).getString(); }

    static List<String> lines(Screening s,CinemaClient client) {
        String host=s.state().hostName;
        return switch (s.notice) {
            case PRIVATE -> List.of(tr("slate.private"),tr("slate.private2"));
            case STARTING -> List.of(tr("slate.starting"));
            case HELD -> List.of(tr("slate.held"),tr("slate.held2",host.isEmpty()?"—":host));
            case CONNECTING -> List.of(tr("slate.connecting"),host.isEmpty()?"":tr("slate.from",host));
            case MODULE -> List.of(tr("slate.module"),Math.round(MediaRuntime.progress()*100)+"%");
            case FAILED -> List.of(tr("slate.failed"),tr("slate.failed2"));
            case HIDDEN -> List.of(tr("slate.hidden"));
            case FAR -> List.of(tr("slate.far"),tr("slate.far2"));
            default -> {
                boolean left=Clock.now()-s.endedAt<60_000 && s.ended.equals("hostLeft");
                yield left?List.of(tr("slate.left"),tr("slate.left2")):List.of(tr("slate.idle"),tr("slate.idle2"));
            }
        };
    }
}

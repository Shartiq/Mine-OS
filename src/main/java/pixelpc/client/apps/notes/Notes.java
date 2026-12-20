package pixelpc.client.apps.notes;

import java.nio.file.Path;
import java.util.UUID;

final class Notes extends pixelpc.Drive {
    Notes() {}
    Notes(Path config,UUID device,UUID account) { super(config,device,account); }
    Notes(Path config,UUID device) { super(config,device); }
}

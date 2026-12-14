package pixelpc.client.apps.steamine;

// A desktop app sold through Steamine. The desktop shows it only when the signed-in
// Steamine account owns it and it is installed on this PC.
public interface SteamineGame {
    String steamineId();
    // Best result for the library and store page, or "" when there is none yet.
    String record();
}

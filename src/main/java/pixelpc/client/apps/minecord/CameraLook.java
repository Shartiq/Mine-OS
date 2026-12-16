package pixelpc.client.apps.minecord;

// Offsets belong to the camera pose only. Never change the local player or send cursor coordinates.
final class CameraLook {
    private double targetYaw,targetPitch;
    double yaw,pitch;

    void cursor(int x,int y) {
        if (x<4 || x>=420 || y<21 || y>=216) {
            targetYaw=targetPitch=0;
            return;
        }
        targetYaw=Math.toRadians(32)*(212-x)/208;
        targetPitch=Math.toRadians(19)*(y-118)/98;
    }

    void tick() {
        yaw+=(targetYaw-yaw)*.32;
        pitch+=(targetPitch-pitch)*.32;
    }
}

package pixelpc;

public enum PhoneModel {
    SPARK("MinePhone SE",1,8,4,Medium.hdd_128,CallHardware.Camera.GO,0xff51ddc1),
    WAVE("MinePhone 12",2,16,8,Medium.ssd_256,CallHardware.Camera.ONE,0xff86afff),
    APEX("MinePhone 17 Pro",3,32,16,Medium.ssd_1024,CallHardware.Camera.PRO,0xffffb36a);

    public final String title;
    public final PcSpecs specs;
    public final CallHardware.Camera camera;
    public final int accent;
    PhoneModel(String title,int cpu,int ram,int gpu,Medium disk,CallHardware.Camera camera,int accent) {
        this.title=title;
        this.specs=new PcSpecs(cpu,ram,gpu,disk);
        this.camera=camera;
        this.accent=accent;
    }
    public String id() { return "phone_"+name().toLowerCase(java.util.Locale.ROOT); }
}

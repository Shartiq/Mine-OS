package pixelpc;

/** Three bit planes: connected, behind the board, tied to a rail. */
public final class Cables {
    private Cables() {}
    public static final int ATX=0, EPS=1, GPU=2, SATA=3, CPU=4, SYS=5, POWER=6, COUNT=7;
    public static final int ALL=(1<<COUNT)-1, REAR=COUNT, TIE=2*COUNT;
    public static final int FRONT_ROUTE=0, REAR_ROUTE=1, TOGGLE_TIE=2, UNPLUG=3;
    public static int missing(int required,int bits) {
        int mask=required&ALL&~bits;
        return mask==0?-1:Integer.numberOfTrailingZeros(mask);
    }
    public static String fault(int socket) {
        return switch(socket) {
            case ATX -> "P01";
            case EPS -> "P02";
            case GPU -> "P03";
            case SATA -> "P04";
            case CPU -> "F01";
            case SYS -> "F02";
            case POWER -> "P05";
            default -> "";
        };
    }
    public static boolean has(int bits,int index) { return (bits&(1<<index))!=0; }
    public static int remove(int bits,int index) {
        return bits&~((1<<index)|(1<<(index+REAR))|(1<<(index+TIE)));
    }
    public static int change(int bits,int required,int plug,int socket,int mode) {
        if (plug<0 || plug>=COUNT || plug!=socket || !has(required,plug)) return bits;
        return switch(mode) {
            case FRONT_ROUTE,REAR_ROUTE -> remove(bits,plug) | (1<<plug) | (mode<<(plug+REAR));
            case TOGGLE_TIE -> has(bits,plug)?bits^(1<<(plug+TIE)):bits;
            case UNPLUG -> remove(bits,plug);
            default -> bits;
        };
    }
    public static int obstruction(int bits) {
        int loose=(bits&ALL)&~((bits>>REAR)|(bits>>TIE));
        // Wide motherboard and graphics bundles occupy twice the vent area.
        return Math.min(45,5*(Integer.bitCount(loose)+Integer.bitCount(loose&5)));
    }
}

package pixelpc;

import java.util.StringJoiner;

// Each release includes the application interfaces of earlier releases.
public enum Edition {
    RETRO("Retro",0,4,0,false,2),
    LITE("Lite",0,4,0,false,1),
    STANDARD("Standard",0,8,0,false,2),
    PRO("Pro",2,16,8,true,3);

    public final String title;
    public final int memory;
    public final Needs needs;
    Edition(String title,int cpu,int ram,int gpu,boolean ssd,int memory) {
        this.title=title;
        this.memory=memory;
        needs=new Needs(null,cpu,ram,gpu,ssd);
    }
    public static Edition parse(String name) {
        for (var e:values()) if (e.name().equals(name)) return e;
        return null;
    }

    public record Needs(Edition os,int cpu,int ram,int gpu,boolean ssd) {
        public boolean meets(PcSpecs pc,int index) {
            return switch(index) {
                case 0 -> os==null || pc.system().ordinal()>=os.ordinal();
                case 1 -> pc.cpu()>=cpu;
                case 2 -> pc.ram()>=ram;
                case 3 -> pc.gpu()>=gpu;
                case 4 -> !ssd || pc.disk()!=null && pc.disk().type.equals("SSD");
                default -> throw new IllegalArgumentException();
            };
        }
        public boolean supports(PcSpecs pc) {
            for (int i=0;i<5;i++) if (!meets(pc,i)) return false;
            return true;
        }
        public String value(int i) {
            return switch(i) {
                case 0 -> os==null?"":os.title+"+";
                case 1 -> cpu==0?"":"M"+cpu+"+";
                case 2 -> ram+" GB";
                case 3 -> gpu==0?"":"G"+gpu+"+";
                case 4 -> ssd?"SSD":"";
                default -> throw new IllegalArgumentException();
            };
        }
        public String summary(PcSpecs pc) {
            var out=new StringJoiner(" · ");
            for (int i=0;i<5;i++) if ((pc==null || !meets(pc,i)) && !value(i).isEmpty()) out.add(value(i));
            return out.toString();
        }
    }

    public static Needs software(String id) {
        return switch(id) {
            case "minestudio" -> new Needs(LITE,1,4,4,false);
            case "minetify" -> new Needs(LITE,0,4,0,false);
            case "mineium" -> new Needs(STANDARD,0,8,0,false);
            case "mine" -> new Needs(LITE,0,8,0,false);
            case "blaster" -> new Needs(STANDARD,1,8,4,false);
            default -> new Needs(RETRO,0,4,0,false);
        };
    }
}

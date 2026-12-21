package pixelpc.client;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.PhoneItem;

final class PhoneShell {
    private enum Page { LOCK, HOME, CALC, ALARM, LIBRARY, INSTALL, DESKTOP }
    private static final Set<String> SUPPORTED=Set.of("blaster","calculator","files","mine","minebank",
        "minecord","mineium","minestudio","minetify","notes","snake","steamine");
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    private static final int WHITE=0xfff6f9ff;
    private static String id(DesktopApp app) {
        String pkg=app.getClass().getPackageName();
        return pkg.substring(pkg.lastIndexOf('.')+1);
    }
    static boolean supported(DesktopApp app) { return SUPPORTED.contains(id(app)); }

    private record Button(int x,int y,int w,int h,Runnable action) {
        boolean hit(double px,double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }
    final PhoneItem.Held held;
    private final Minecraft mc;
    private final int accent;
    private final PhoneAlarm alarm;
    private final PhoneCalc calc=new PhoneCalc();
    private final ArrayList<Button> buttons=new ArrayList<>();
    private Page page=Page.LOCK;
    private String pending="";
    private int mx,my,offset;

    private static final Set<String> OPTIONAL=Set.of("mineium","steamine","minestudio","minetify");
    private final java.nio.file.Path file;
    private final Set<String> installed=new java.util.TreeSet<>();
    private DesktopApp installing;
    private int remaining;

    PhoneShell(PhoneItem.Held held,Minecraft mc,java.util.UUID device) {
        file=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
            .resolve("mine-os-mobile").resolve(device+".txt");
        try {
            if (java.nio.file.Files.exists(file)) installed.addAll(java.nio.file.Files.readAllLines(file));
            installed.retainAll(OPTIONAL);
        } catch (java.io.IOException error) { warn(error); }
        this.held=held;
        this.mc=mc;
        accent=held.model().accent;
        alarm=new PhoneAlarm(mc.player.getUUID(),held.serial());
    }

    boolean portrait() { return page!=Page.DESKTOP; }
    void home() { installing=null; pending=""; page=Page.HOME; buttons.clear(); }
    boolean back() {
        if (page==Page.HOME || page==Page.LOCK) return false;
        home();
        return true;
    }

    private void launch(Apps apps,String name) {
        pending=name;
        page=Page.DESKTOP;
        if (apps!=null) afterLogin(apps);
    }

    private static void warn(java.io.IOException error) {
        System.getLogger("Mine-OS").log(System.Logger.Level.WARNING,"Mobile apps",error);
    }

    boolean installed(DesktopApp app) {
        return !OPTIONAL.contains(id(app)) || installed.contains(id(app));
    }

    private void open(Apps apps,DesktopApp app) {
        if (!installed(app)) {
            page=Page.INSTALL;
            installing=app;
            remaining=held.model().specs.installTicks();
        } else {
            page=Page.DESKTOP;
            apps.openNotification(app);
        }
    }

    void tick(Apps apps) {
        if (page!=Page.INSTALL || --remaining>0) return;
        var app=installing;
        installing=null;
        if (!apps.mobileApps().contains(app)) { home(); return; }
        installed.add(id(app));
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.write(file,installed);
        } catch (java.io.IOException error) { warn(error); }
        apps.installations(this::installed);
        open(apps,app);
    }

    void afterLogin(Apps apps) {
        if (pending.equals("library")) { page=Page.LIBRARY; offset=0; }
        else if (!pending.isEmpty()) {
            page=Page.LIBRARY;
            for (var app:apps.mobileApps()) if (id(app).equals(pending)) {
                open(apps,app);
                break;
            }
        }
        pending="";
    }

    private static float scale(int w,int h) { return Math.min(w/215f,h/358f); }
    void click(double x,double y,int w,int h) {
        float s=scale(w,h);
        for (var b:buttons) if (b.hit((x-w*.5)/s+96,(y-h*.5)/s+161)) {
            buttons.clear();
            b.action.run();
            return;
        }
    }

    private String tr(String name) { return Component.translatable("phone.pixelpc."+name).getString(); }
    private void text(GuiGraphicsExtractor g,String value,int x,int y,float size,int color) {
        g.pose().pushMatrix();
        g.pose().translate(x,y).scale(size,size);
        g.text(mc.font,value,-mc.font.width(value)/2,0,color,false);
        g.pose().popMatrix();
    }
    private static void box(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        g.fill(x+3,y,x+w-3,y+1,color);
        g.fill(x+1,y+1,x+w-1,y+3,color);
        g.fill(x,y+3,x+w,y+h-3,color);
        g.fill(x+1,y+h-3,x+w-1,y+h-1,color);
        g.fill(x+3,y+h-1,x+w-3,y+h,color);
    }
    private void button(GuiGraphicsExtractor g,int x,int y,int w,int h,String title,Runnable action) {
        var b=new Button(x,y,w,h,action);
        buttons.add(b);
        box(g,x,y,w,h,b.hit(mx,my)?0xff46628d:0xee182941);
        text(g,title,x+w/2,y+h/2-4,1,WHITE);
    }

    void draw(GuiGraphicsExtractor g,int w,int h,int x,int y,Apps apps,int progress) {
        buttons.clear();
        float s=scale(w,h);
        mx=(int)((x-w*.5)/s+96);
        my=(int)((y-h*.5)/s+161);
        g.pose().pushMatrix();
        g.pose().translate((w-192*s)/2,(h-322*s)/2).scale(s,s);
        box(g,-6,-6,204,334,accent);
        box(g,-5,-5,202,332,0xff080e19);
        box(g,0,0,192,322,0xff132440);
        for (int i=0;i<192;i+=3) {
            int ridge=(int)(19*Math.sin(i*.029));
            g.fill(i,118+ridge,i+3,318,0xff234367);
            g.fill(i,170-ridge,i+3,318,0xff30557b);
            g.fill(i,222+ridge,i+3,318,0xff1d3454);
        }
        String capture=apps==null?"":apps.captureStatus();
        if (capture.isEmpty()) box(g,75,5,42,10,0xff080e19);
        else {
            box(g,67,3,58,16,0xff117958);
            text(g,capture,96,7,1,WHITE);
            buttons.add(new Button(67,3,58,16,()->{
                installing=null;
                launch(apps,"minecord");
            }));
        }
        var now=LocalDateTime.now();
        text(g,CLOCK.format(now),29,7,.9f,WHITE);
        text(g,alarm.enabled?"AL  5G":"5G",160,7,.9f,accent);
        if (page==Page.LOCK || page==Page.HOME) {
            var locale=Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_','-'));
            var date=now.format(DateTimeFormatter.ofPattern("EEE, d MMMM yyyy",locale));
            text(g,CLOCK.format(now),96,40,3.3f,WHITE);
            text(g,date,96,79,Math.min(1f,174f/mc.font.width(date)),WHITE);
        }
        switch (page) {
            case LOCK -> {
                text(g,held.model().title,96,178,1.5f,accent);
                text(g,"Mine-OS Mobile",96,202,1,WHITE);
                if (progress<100) {
                    g.fill(36,268,156,272,0xff112038);
                    g.fill(36,268,36+progress*120/100,272,accent);
                } else button(g,20,255,152,30,tr("unlock"),this::home);
            }
            case HOME -> {
                String[] names={"Minecord","Mineium","Steamine",tr("calc"),tr("alarm"),tr("apps")};
                String[] marks={"M","@","S","+","AL","::"};
                int[] colors={0xff6364cb,0xff148e88,0xff17529a,0xffb76330,0xffb34568,0xff455576};
                for (int i=0;i<6;i++) {
                    int cx=36+i%3*60,top=113+i/3*70;
                    int index=i;
                    var b=new Button(cx-28,top,56,56,()->{
                        switch (index) {
                            case 3 -> page=Page.CALC;
                            case 4 -> page=Page.ALARM;
                            default -> launch(apps,switch (index) {
                                case 0 -> "minecord"; case 1 -> "mineium"; case 2 -> "steamine"; default -> "library";
                            });
                        }
                    });
                    buttons.add(b);
                    if (b.hit(mx,my)) box(g,cx-21,top-2,42,42,accent);
                    box(g,cx-19,top,38,38,colors[i]);
                    text(g,marks[i],cx,top+11,1.8f,WHITE);
                    if (OPTIONAL.contains(names[i].toLowerCase(Locale.ROOT)) && !installed.contains(names[i].toLowerCase(Locale.ROOT)))
                        text(g,"+",cx+14,top+2,1,WHITE);
                    text(g,names[i],cx,top+44,Math.min(.9f,55f/mc.font.width(names[i])),WHITE);
                }
                button(g,22,257,148,29,"Mine-OS  /  "+held.model().title,()->launch(apps,""));
            }
            case CALC -> {
                box(g,12,35,168,45,0xff0a192d);
                text(g,calc.display(),96,51,Math.min(1.6f,158f/mc.font.width(calc.display())),accent);
                for (int i=0;i<PhoneCalc.KEYS.length();i++) {
                    char key=PhoneCalc.KEYS.charAt(i);
                    int size=i<16?42:84;
                    button(g,14+i%4*size,90+i/4*41,size-4,36,String.valueOf(key),()->calc.press(key));
                }
            }
            case ALARM -> {
                text(g,tr("alarm"),96,50,1.6f,WHITE);
                text(g,String.format(Locale.ROOT,"%02d:%02d",alarm.minute/60,alarm.minute%60),96,135,3,accent);
                for (int i=0;i<4;i++) {
                    int delta=(i%2==0?60:1)*(i<2?1:-1);
                    button(g,37+i%2*67,i<2?90:176,51,28,i<2?"+":"-",()->alarm.adjust(delta));
                }
                button(g,26,232,140,34,tr(alarm.enabled?"on":"off"),()->alarm.adjust(0));
            }
            case INSTALL -> {
                apps.icon(g,installing,96,92,2);
                text(g,installing.title(),96,154,1.3f,WHITE);
                int percent=100-remaining*100/held.model().specs.installTicks();
                g.fill(26,185,166,190,0xff111c33);
                g.fill(26,185,26+140*percent/100,190,accent);
                text(g,tr("install")+"  "+percent+"%",96,206,1,WHITE);
            }
            case LIBRARY -> {
                var list=apps.mobileApps();
                if (offset>=list.size()) offset=0;
                for (int i=0;i<6 && i+offset<list.size();i++) {
                    var app=list.get(i+offset);
                    int top=27+38*i;
                    button(g,9,top,174,34,mc.font.plainSubstrByWidth(app.title(),100),()->open(apps,app));
                    if (!installed(app)) text(g,"+",166,top+10,1.5f,accent);
                    apps.icon(g,app,27,top+6,1);
                }
                if (offset>0) button(g,12,261,80,25,"<",()->offset-=6);
                if (offset+6<list.size()) button(g,100,261,80,25,">",()->offset+=6);
            }
            default -> {}
        }
        if (page!=Page.LOCK) {
            buttons.add(new Button(35,293,122,28,this::home));
            box(g,62,305,68,6,accent);
        }
        g.pose().popMatrix();
    }
}

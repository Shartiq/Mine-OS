package pixelpc.client;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.UUID;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import pixelpc.Control;
import pixelpc.Hardware;

final class DesktopScreen extends Screen {
    private static final java.util.List<Identifier> WALLS=DesktopPreferences.BACKGROUNDS.stream()
        .map(id->Identifier.fromNamespaceAndPath("pixelpc","textures/gui/"+id+".png")).toList();
    private static final Identifier MEADOW=Identifier.fromNamespaceAndPath("pixelpc","textures/gui/meadow.png");
    private Identifier wallpaper(int index) { return specs.classic() && index==0?MEADOW:WALLS.get(index); }
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final int W = 424, H = 240, BAR = 220;
    private static final int WHITE = 0xffffffff, INK = 0xff123669, MINT = 0xff78ffd1;
    private static final int READY = 88;
    private final BlockPos pos;
    private final UUID device;
    private final LoginPanel login;
    private final LocalGallery gallery=new LocalGallery();
    private final CustomWallpaper photo=new CustomWallpaper();
    private DesktopPreferences prefs;
    private final KeyboardLayout keyboard=new KeyboardLayout();
    private String language="--";
    private int refresh;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yy");
    private Apps apps;
    private DesktopTools tools;
    private final IdentityPanel profile;
    private boolean signed,guest;
    private String identity="";
    private int age,bootElapsed;
    private final pixelpc.PcSpecs specs;
    private boolean menu, about, settings;
    private int previewTheme=-1;
    private DesktopPreferences.Draft welcome;
    private SystemSetup setup;
    private PhoneShell phone;

    static void openPhone(net.minecraft.client.Minecraft mc,Control packet) {
        if (mc.player==null) return;
        String[] parts=packet.value().split(" ");
        if (parts.length!=4) return;
        try {
            var held=new pixelpc.PhoneItem.Held(pixelpc.PhoneModel.valueOf(parts[0]),
                net.minecraft.world.InteractionHand.valueOf(parts[1]),UUID.fromString(parts[2]));
            var screen=new DesktopScreen(mc.player.blockPosition(),true,UUID.fromString(parts[3]),
                UUID.fromString(packet.target()),held.model().specs);
            screen.phone=new PhoneShell(held,mc,screen.device,screen.login,()->screen.lock(false));
            mc.setScreen(screen);
        } catch (IllegalArgumentException invalid) { return; }
    }

    private void setup() {
        if (phone!=null) return;
        menu=about=settings=false;
        tools.close();
        apps.cancelDrag();
        setup=new SystemSetup(font,specs,apps,guest,os->
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new Control("installOS",login.token.toString(),os.name())));
    }

    DesktopScreen(BlockPos pos, boolean coldBoot, UUID device, UUID session,pixelpc.PcSpecs specs) {
        super(Component.literal("Mine-OS"));
        this.specs=specs;
        this.pos = pos;
        this.device=device;
        login=new LoginPanel(minecraft.font,session);
        login.retro=specs.classic();
        profile=new IdentityPanel(minecraft.font,login,device);
        prefs=new DesktopPreferences(net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("mine-os-desktop.properties"),specs.classic());
        age = coldBoot ? 0 : READY;
    }

    private TowerBios bios;
    private int postBoard;
    private int rgb;
    private int temperature=-1, nextLoad;
    private void towerCommand(String action,String value) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
            new Control(action,login.token.toString(),value));
    }
    void receive(CustomPacketPayload packet) {
        if (apps!=null && packet instanceof Control restriction && restriction.action().equals("restricted")) {
            apps.notifications.post("Mine-OS",ui("blocked_"+restriction.target()),null);
            return;
        }
        if (packet instanceof Control led && led.action().equals("rgb") && login.token.toString().equals(led.target())) {
            rgb=Integer.parseInt(led.value());
            return;
        }
        if (packet instanceof Control board && board.action().equals("postBoard")) {
            if (login.token.toString().equals(board.target()) && board.value().matches("[0-3]"))
                postBoard=board.value().charAt(0)-'0';
            return;
        }
        if (packet instanceof Control data && data.action().equals("sensors")) {
            if (phone==null && login.token.toString().equals(data.target())) {
                try {
                    var status=pixelpc.TowerCooling.Status.read(data.value());
                    if (bios==null) bios=new TowerBios(minecraft.font,specs,age<READY,postBoard,v->towerCommand("cooling",v));
                    bios.update(status);
                    temperature=status.peak();
                } catch (IllegalArgumentException ignored) {}
            }
            return;
        }
        if (packet instanceof Control data && data.action().equals("temperature")) {
            if (login.token.toString().equals(data.target())) {
                try { temperature=Math.clamp(Integer.parseInt(data.value()),0,100); }
                catch (NumberFormatException ignored) {}
            }
            return;
        }
        if (packet instanceof Control result && result.action().equals("osError")) {
            if (setup!=null && result.target().equals(login.token.toString())) setup.fail(result.value());
            return;
        }
        if (packet instanceof Control data && data.action().equals("idSaved")) {
            if (apps==null && login.token.toString().equals(data.target())) login.saved(data.value());
            return;
        }
        if (packet instanceof Control data && data.action().equals("idProfile")) {
            if (signed && login.token.toString().equals(data.target())) {
                profile.receive(data.value());
                if (!profile.name.isEmpty()) identity=profile.name;
            }
            return;
        }
        if (packet instanceof Control cmd && cmd.action().equals("mineid")) {
            if (apps!=null || !login.token.toString().equals(cmd.target())) return;
            String[] reply=cmd.value().split("\\|",-1);
            if (reply.length!=3 || !reply[0].equals("ok")) {
                login.fail(reply[0]);
                return;
            }
            UUID account;
            try { account=UUID.fromString(reply[1]); }
            catch (IllegalArgumentException bad) { login.fail("storage"); return; }
            guest=reply[2].equals("-");
            signed=!guest && !reply[2].isEmpty();
            identity=signed?reply[2]:LoginPanel.tr(guest?"guest":"offline");
            profile.name=identity;
            if (guest) { prefs.shortcuts=true; prefs.wallpaper=0; }
            if (phone==null && !guest && prefs.custom) photo.load(prefs,false);
            apps=new Apps(minecraft,pos,device,account,prefs,guest,signed,login.token,specs,phone==null?null:phone.held.model());
            if (phone==null && !guest) apps.gallery(()->{ settings=true; gallery.open=true; });
            apps.personalize=()->settings=true;
            if (!guest && prefs.loadFailed) apps.notifications.post("Mine-OS",ui("prefsRecovery"),null);
            if (phone==null && !guest && prefs.firstRun) welcome=prefs.draft();
            if (phone==null) tools=new DesktopTools(apps,minecraft.font,prefs,guest,()->settings=true);
            if (phone!=null) {
                apps.installations(phone::installed);
                phone.afterLogin(apps);
            }
        } else if (apps!=null) {
            apps.receive(packet);
            if (tools!=null && packet instanceof pixelpc.DiskPacket disk && disk.session().equals(login.token)
                    && (disk.action().endsWith("change") || disk.action().equals("removed"))) tools.sharedChanged(disk.action());
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (minecraft.level == null || minecraft.player == null
                || (phone!=null ? bootElapsed>2 && !phone.held.active(minecraft.player)
                    : !minecraft.player.isWithinBlockInteractionRange(pos,1.0)
                      || !Hardware.usable(minecraft.level.getBlockState(pos)))) {
            onClose();
            return;
        }
        if (bios!=null && apps!=null) apps.tasks.sensors(bios.status);
        if (apps!=null && phone!=null) {
            apps.tick();
            phone.tick(apps);
        } else if (apps!=null) {
            boolean wasLoading=photo.busy();
            photo.tick(prefs);
            if (wasLoading && !photo.busy() && photo.failed) apps.notifications.post("Mine-OS",ui("photoError"),null);
            gallery.tick();
            apps.tick();
            profile.tick();
            if (refresh++%5==0) language=keyboard.current();
        } else login.tick();
        if (bios!=null) {
            if (nextLoad++%20==0) {
                var load=apps==null?new pixelpc.TowerCooling.Load(age<READY?40:3,2,6,age<READY?65:0):apps.tasks.components();
                towerCommand("pcLoad",load.wire());
            }
            bios.tick();
            if (bios.open) return;
        } else if (temperature>=0 && nextLoad++%20==0) {
            int load=apps==null?(age<READY?40:0):apps.tasks.percent(0)+apps.tasks.percent(1);
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new Control("load",login.token.toString(),Integer.toString(load)));
        }
        if (setup!=null) setup.tick();
        if (age<READY) age=Math.min(READY,++bootElapsed*READY/specs.bootTicks());
    }

    private float scale() { return Math.min(width / (W+12f), height / (H+12f)); }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float dt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
        if (phone!=null) {
            g.fill(0,0,width,height,0x52203656);
            phone.draw(g,width,height,mx,my,apps,age*100/READY);
            return;
        }
        float s = scale();
        g.pose().pushMatrix();
        g.pose().translate((width-W*s)/2, (height-H*s)/2).scale(s, s);
        g.fill(-5,-5,W+5,H+6,0xff252933);
        g.fill(-4,-4,W+4,H+4,specs.retro()?0xffe3ddc6:0xff545967);
        if (specs.retro()) {
            g.fill(-4,H+2,W+4,H+5,0xffa7a089);
            for (int x=8;x<61;x+=4) g.fill(x,H+2,x+2,H+5,0xff595748);
        }
        g.fill(-2,-2,W+2,H+2,0xff111521);
        g.fill(W-21, H+3, W-14, H+4, MINT);
        if (bios!=null && bios.open) bios.draw(g,(int)((mx-width/2.0)/scale()+W/2.0),(int)((my-height/2.0)/scale()+120));
        else if (age < READY) {
            g.fill(0,0,W,H,0xff030913);
            g.pose().pushMatrix();
            g.pose().translate((W-320)/2f,0f);
            if (specs.classic()) Retro.boot(g,font,age+dt,specs);
            else boot(g, age + dt);
            g.pose().popMatrix();
        }
        else desktop(g, (int)((mx-width/2f)/s+W/2.0), (int)((my-height/2f)/s+120));
        g.pose().popMatrix();
    }

    private void boot(GuiGraphicsExtractor g, float t) {
        g.fill(0,0,320,H,0xff030913);
        if (t < 8) {
            int x = Math.min(160, 1+(int)(t*35));
            int y = 1+(int)(Math.max(0,t-5)*38);
            g.fill(160-x,120-y,160+x,120+y, t < 5 ? MINT : 0xff15434a);
        } else if (t < 38) {
            g.text(font, "PIXEL PC   /   POST  1.0", 16, 20, MINT, false);
            g.fill(16,34,304,35,0xff226359);
            String[] tests = {specs.processor(), specs.ram()+" GB RAM", specs.graphics(), specs.storage()};
            for (int i=0; i<tests.length; i++) {
                int y = 48+i*14;
                float elapsed = t-10-5*i;
                if (elapsed < 0) break;
                g.text(font, "> "+tests[i], 16,y,WHITE,false);
                g.text(font, elapsed < 4 ? "..." : "[ OK ]", 260,y,MINT,false);
            }
            if (t > 30) g.text(font, "C:\\> BOOT _", 16,116,MINT,false);
        } else {
            // Grass tiles snap into place, bottom row first.
            for (int i=0; i<16; i++) {
                float drop = Math.max(0, 1-(t-38-i)/6);
                if (drop >= 1) continue;
                int x = 144+i%4*8, y = 100-i/4*8-(int)(drop*60);
                int color = i>=12 ? 0xff92e151 : i>=8 && i%3!=0 ? 0xff509631
                    : i%3==0 ? 0xff955539 : 0xffc48655;
                g.fill(x,y,x+8,y+8,color);
            }
            if (t>=58) {
                centered(g, "Mine-OS "+specs.system().title, 120, WHITE);
                for (int i=0; i<16; i++) {
                    int x = 105+i*7;
                    g.fill(x,152,x+5,157, i < (t-58)*16/27 ? MINT : 0xff233549);
                }
            }
        }
        for (int y=0; y<H; y+=3) g.fill(0,y,320,y+1,0x18000000);
    }

    private void centered(GuiGraphicsExtractor g, String text, int y, int color) {
        g.text(font,text,160-font.width(text)/2,y,color,false);
    }

    private String label(String key) {
        return Component.translatable("gui.pixelpc."+key).getString();
    }

    private void drawHardware(GuiGraphicsExtractor g) {
        int used=apps.memory(),total=specs.ram();
        var game=specs.launch(true,used,6);
        g.fill(0,0,W,BAR,0x88051023);
        g.fill(55,18,369,205,0xff132139);
        if (specs.classic()) Retro.bar(g,55,18,369,43,0xff579cff,0xff144ac2);
        else g.fill(55,18,369,20,MINT);
        g.text(font,"Mine-OS "+specs.system().title,68,28,WHITE,false);
        g.fill(209,23,338,40,0xff215ea5);
        g.text(font,font.plainSubstrByWidth(label("os.manage"),119),214,27,WHITE,false);
        g.fill(345,24,361,39,0xffb64552);
        g.text(font,"×",350,27,WHITE,false);
        String[] keys={"CPU","GPU","RAM",label("pc.drive")};
        String[] values={specs.processor(),specs.graphics(),used+" / "+total+" GB",specs.storage()};
        for (int i=0;i<keys.length;i++) {
            int y=47+i*18;
            g.fill(66,y,358,y+16,0xff1e3251);
            g.text(font,keys[i],73,y+4,0xffb8cbea,false);
            g.text(font,values[i],157,y+4,WHITE,false);
            if (i==2) {
                g.fill(252,y+6,348,y+10,0xff415575);
                g.fill(252,y+6,252+Math.min(96,96*used/total),y+10,used>total?0xffff9b66:MINT);
            }
        }
        String[] names={"boot","install","game"};
        int[] times={specs.bootTicks(),specs.installTicks(),game.ticks()};
        for (int i=0;i<3;i++) {
            int y=126+15*i;
            g.text(font,label("pc."+names[i]),70,y,WHITE,false);
            g.text(font,String.format(java.util.Locale.ROOT,"%.2f s",times[i]/20.0),299,y,MINT,false);
        }
        g.text(font,label("pc.limit")+" "+game.limit(),70,174,0xffffd381,false);
        g.text(font,font.plainSubstrByWidth(label("pc.tip"+game.limit().replace("/","")),286),70,188,0xffc8d9f2,false);
    }

    private void desktop(GuiGraphicsExtractor g, int mx, int my) {
        g.blit(RenderPipelines.GUI_TEXTURED,photo.background(wallpaper(prefs.wallpaper),prefs),0,0,0f,0f,W,H,W,H);
        if (apps==null) { login.render(g,mx,my); return; }
        if (specs.classic()) Retro.taskbar(g,font,label("start"),prefs.bar(0),menu || (mx>=0 && mx<58 && my>=BAR));
        else modernBar(g,mx,my);
        clock(g);
        drawDesktop(g,mx,my);
    }

    private int systemBar() {
        if (specs.classic()) return 0xff2254be;
        return switch(specs.system()) {
            case PRO -> 0xff302058;
            case LITE -> 0xff0c4349;
            default -> 0xff12182a;
        };
    }

    private void modernBar(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(0,BAR,W,H,prefs.bar(systemBar()));
        g.fill(0,BAR,W,BAR+2,0xff373f59);
        g.fill(0,BAR,58,H,menu || (mx>=0 && mx<58 && my>=BAR) ? 0xff5360bc : 0xff262f52);
        g.fill(0,BAR,58,BAR+2,prefs.color());
        g.fill(6,226,16,235,0xffb57445);
        g.fill(6,225,16,229,0xffadf050);
        g.text(font,label("start"),21,226,WHITE);
        g.fill(W-47,BAR+1,W,H,0xff1e263b);
        g.fill(W-46,BAR+6,W-45,H-5,0xff434f68);
    }

    private void clock(GuiGraphicsExtractor g) {
        var now=LocalDateTime.now();
        g.text(font,now.format(CLOCK),W-37,222,WHITE,false);
        g.pose().pushMatrix();
        g.pose().translate(W-42,232);
        g.pose().scale(.8f,.8f);
        if (temperature<0) g.text(font,now.format(DATE),0,0,0xffc5d6ef,false);
        else g.text(font,(temperature>=85?"! ":"")+temperature+" °C",6,0,
            temperature>=85?0xffff746a:temperature>=70?0xffffcf66:MINT,false);
        g.pose().popMatrix();
    }

    private void drawDesktop(GuiGraphicsExtractor g,int mx,int my) {
        boolean overlay=welcome!=null || setup!=null || menu || about || settings || profile.open || tools.active();
        overlay|=apps.tasks.open;
        boolean covered=overlay || apps.previewHit(mx,my);
        apps.render(g,covered?-1:mx,covered?-1:my);
        if (!overlay) apps.drawPreview(g,mx,my);
        if (welcome!=null) { drawWelcome(g,mx,my); return; }
        if (apps.tasks.open) { g.nextStratum(); apps.tasks.rgb=rgb; apps.tasks.draw(g,mx,my); return; }
        tools.tray.draw(g,mx,my,!overlay,language);
        tools.draw(g,mx,my);
        if (setup!=null) { setup.draw(g,mx,my); return; }
        if (profile.open) { profile.render(g,mx,my); return; }
        if (gallery.open) { gallery.draw(g,font,prefs,mx,my,photo); return; }
        if (settings) renderSettings(g,mx,my);
        if (about) {
            drawHardware(g);
        }
        if (menu && specs.classic()) {
            Retro.start(g,font,identity,signed,mx,my);
            apps.launcher(g,mx,my);
        } else if (menu) {
            g.fill(0,signed?8:30,142,BAR,0xff12182a);
            if (signed) {
                g.fill(2,10,91,30,mx>=2 && mx<91 && my>=10 && my<30?0xff5964db:0xff344371);
                g.fill(93,10,140,30,mx>=93 && mx<140 && my>=10 && my<30?0xff5964db:0xff344371);
                g.text(font,"MineID",9,16,WHITE,false);
                g.text(font,LoginPanel.tr("lock"),97,16,WHITE,false);
            }
            boolean switchHover=mx>=2 && mx<140 && my>=32 && my<52;
            g.fill(2,32,140,52,switchHover?0xff47578b:0xff283351);
            String action=LoginPanel.tr("switch");
            g.text(font,font.plainSubstrByWidth(identity,120-font.width(action)),7,38,MINT,false);
            g.text(font,action,134-font.width(action),38,WHITE,false);
            g.fill(3,54,72,70,mx>=3 && mx<72 && my>=54 && my<70?0xff526fba:0xff2a4066);
            g.text(font,Component.translatable("gui.pixelpc.fs.search").getString(),7,58,WHITE,false);
            apps.launcher(g,mx,my);
            for (int i=0;i<3;i++) {
                int y=158+i*20;
                boolean hover=mx>=2 && mx<140 && my>=y && my<y+20;
                g.fill(2,y,140,y+20,hover ? 0xff5964db : 0xff202740);
                g.text(font,label(i==0 ? "settings" : i==1 ? "about" : "exit"),9,y+6,WHITE,false);
            }
        }
    }

    private static final int CLOSE=-2, SHORTCUTS=-3, ANIMATIONS=-4, QUIET=-5, COLOR=-10, TASKBAR=-20;
    private static int tileX(int index) { return 153+86*(index%3); }
    private static int tileY(int index) { return 31+51*(index/3); }

    private static int settingAt(double x,double y) {
        if (x>=394 && x<410 && y>=8 && y<24) return CLOSE;
        if (x>=153 && x<288 && y>=186 && y<206) return SHORTCUTS;
        if (x>=18 && x<141) {
            if (y>=172 && y<208 && (x-18)%31<28 && (y-172)%18<15)
                return TASKBAR-(int)((x-18)/31)-4*(int)((y-172)/18);
            if (y>=104 && y<126) return ANIMATIONS;
            if (y>=130 && y<152) return QUIET;
            if (y>=50 && y<98 && (x-18)%41<37 && (y-50)%24<20)
                return COLOR-(int)((x-18)/41)-3*(int)((y-50)/24);
        }
        for (int i=0;i<WALLS.size();i++) {
            int left=tileX(i), top=tileY(i);
            if (x>=left && x<left+80 && y>=top && y<top+47) return i;
        }
        return -1;
    }

    private static boolean hoverRect(int x,int y,int l,int t,int w,int h) {
        return x>=l && x<l+w && y>=t && y<t+h;
    }
    private void drawWelcome(GuiGraphicsExtractor g,int mx,int my) {
        g.nextStratum();
        g.fill(0,0,W,H,0x99070d1b);
        g.fill(41,17,383,218,0xff111b30);
        var d=welcome;
        int accent=d.theme<0?prefs.color():DesktopPreferences.COLORS[DesktopPreferences.THEMES.get(d.theme).accent()];
        for (int i=0;i<3;i++) g.fill(41+114*i,17,153+114*i,20,i<=d.step?accent:0xff33425e);
        g.text(font,"Mine-OS   /   "+(d.step+1)+" / 3",56,30,accent,false);
        g.text(font,ui("intro"+d.step),56,46,WHITE,false);
        if (d.step==0) {
            for (int i=0;i<9;i++) {
                int x=56+105*(i%3),y=61+35*(i/3);
                g.fill(x,y,x+100,y+32,i==d.theme?accent:hoverRect(mx,my,x,y,100,32)?WHITE:0xff31405a);
                g.blit(RenderPipelines.GUI_TEXTURED,wallpaper(i),x+2,y+2,0f,19f,96,16,96,54);
                g.fill(x+2,y+18,x+98,y+30,0xff101a30);
                g.fill(x+4,y+4,x+13,y+13,DesktopPreferences.COLORS[DesktopPreferences.THEMES.get(i).accent()]);
                String title=themeName(i);
                g.text(font,title,x+50-font.width(title)/2,y+20,WHITE,false);
            }
        } else if (d.step==1) {
            for (int i=0;i<3;i++) {
                int y=65+33*i;
                boolean enabled=i==0?d.shortcuts:i==1?d.animations:d.quiet;
                g.fill(56,y,366,y+27,hoverRect(mx,my,56,y,310,27)?0xff354664:0xff22304c);
                g.text(font,i==0?label("shortcuts"):ui(i==1?"animations":"quiet"),66,y+9,WHITE,false);
                g.fill(328,y+7,356,y+20,enabled?accent:0xff53617b);
                int k=enabled?344:330;
                g.fill(k,y+9,k+10,y+18,INK);
            }
        } else {
            g.text(font,ui("volume")+"    "+d.volume+"%",56,76,accent,false);
            g.fill(56,103,366,109,0xff374663);
            int x=56+310*d.volume/100;
            g.fill(56,103,x,109,accent);
            g.fill(x-2,99,x+3,113,WHITE);
            g.fill(56,128,366,155,d.muted?accent:0xff253755);
            g.text(font,ui("silent")+"    "+(d.muted?"[x]":"[ ]"),66,137,d.muted?INK:WHITE,false);
        }
        if (prefs.saveFailed) g.text(font,label("save_failed"),56,166,0xffffaaaa,false);
        for (int i=0;i<3;i++) {
            if (i==1 && d.step==0) continue;
            int x=i==0?56:i==1?209:290;
            g.fill(x,180,x+76,204,i==2?accent:hoverRect(mx,my,x,180,76,24)?0xff40587a:0xff253755);
            String text=ui(i==0?"skipIntro":i==1?"prevIntro":d.step==2?"doneIntro":"nextIntro");
            g.text(font,text,x+38-font.width(text)/2,188,i==2?INK:WHITE,false);
        }
    }
    private void welcomeClick(int x,int y) {
        var d=welcome;
        if (hoverRect(x,y,56,180,76,24) || d.step==2 && hoverRect(x,y,290,180,76,24)) {
            boolean skip=x<132;
            prefs.finish(skip?null:d);
            DesktopAudio.set(prefs.output());
            if (prefs.saveFailed) apps.notifications.post("Mine-OS",label("save_failed"),null);
            welcome=null;
            return;
        }
        if (hoverRect(x,y,290,180,76,24)) d.step++;
        else if (d.step>0 && hoverRect(x,y,209,180,76,24)) d.step--;
        else if (d.step==0 && hoverRect(x,y,56,61,315,105) && (x-56)%105<100 && (y-61)%35<32) {
            int choice=(y-61)/35*3+(x-56)/105;
            d.theme=d.theme==choice?-1:choice;
        } else if (d.step==1 && hoverRect(x,y,56,65,310,99) && (y-65)%33<27) {
            switch ((y-65)/33) {
                case 0 -> d.shortcuts=!d.shortcuts;
                case 1 -> d.animations=!d.animations;
                case 2 -> d.quiet=!d.quiet;
            }
        } else if (d.step==2 && hoverRect(x,y,56,94,311,24)) {
            d.volume=(int)Math.round((x-56)*100.0/310);
            d.muted=false;
        } else if (d.step==2 && hoverRect(x,y,56,128,310,27)) d.muted=!d.muted;
        else return;
        prefs.checkpoint(d);
    }

    private String themeName(int index) {
        return label(specs.classic() && index==0?"meadow":DesktopPreferences.BACKGROUNDS.get(index));
    }
    private void renderThemes(GuiGraphicsExtractor g,int mx,int my) {
        int hover=settingAt(mx,my);
        var theme=DesktopPreferences.THEMES.get(previewTheme);
        int accent=DesktopPreferences.COLORS[theme.accent()];
        int bar=theme.bar()==0?systemBar():DesktopPreferences.BARS[theme.bar()];
        g.text(font,ui("themeStore"),17,12,WHITE,false);
        g.text(font,ui("included"),155,12,accent,false);
        g.text(font,"x",399,11,hover==CLOSE?0xffff808d:WHITE,false);
        for (int i=0;i<WALLS.size();i++) {
            int x=tileX(i),y=tileY(i);
            var item=DesktopPreferences.THEMES.get(i);
            int tint=DesktopPreferences.COLORS[item.accent()];
            g.fill(x,y,x+80,y+47,previewTheme==i?tint:hover==i?WHITE:0xff354363);
            g.blit(RenderPipelines.GUI_TEXTURED,wallpaper(i),x+2,y+2,0f,0f,76,37,76,37);
            g.fill(x+2,y+38,x+78,y+45,item.bar()==0?systemBar():DesktopPreferences.BARS[item.bar()]);
            g.fill(x+4,y+39,x+18,y+44,tint);
        }
        g.text(font,font.plainSubstrByWidth(themeName(previewTheme),125),18,35,accent,false);
        g.blit(RenderPipelines.GUI_TEXTURED,wallpaper(previewTheme),18,50,0f,0f,124,70,124,70);
        g.fill(45,62,115,102,0xff1b2437);
        g.fill(45,62,115,65,accent);
        g.fill(51,72,103,76,0xff91a8c6);
        g.fill(51,81,84,85,0xff91a8c6);
        g.fill(87,91,109,98,accent);
        g.fill(18,112,142,121,bar);
        g.fill(20,114,40,119,accent);
        for (int i=0;i<3;i++) {
            int y=131+26*i;
            boolean hoverButton=mx>=18 && mx<142 && my>=y && my<y+21;
            g.fill(18,y,142,y+21,i==0?hoverButton?WHITE:accent:hoverButton?0xff435477:0xff263651);
            String title=ui(i==0?"themeApply":i==1?"themeReset":"cancel");
            g.text(font,title,80-font.width(title)/2,y+6,i==0?INK:WHITE,false);
        }
        if (prefs.saveFailed) g.text(font,label("save_failed"),154,191,0xffff9d9d,false);
    }
    private void themeClick(int action,double x,double y) {
        if (action>=0) previewTheme=action;
        else if (action==CLOSE) previewTheme=-1;
        else if (x>=18 && x<142 && y>=131 && y<204 && (y-131)%26<21) {
            switch ((int)(y-131)/26) {
                case 0 -> {
                    prefs.applyTheme(previewTheme);
                    photo.failed=false;
                    if (!guest) prefs.save();
                    if (guest || !prefs.saveFailed) { previewTheme=-1; settings=false; }
                }
                case 1 -> previewTheme=0;
                case 2 -> previewTheme=-1;
            }
        }
    }

    private void renderSettings(GuiGraphicsExtractor g,int mx,int my) {
        int hover=settingAt(mx,my);
        g.fill(8,5,416,213,0xff141a2b);
        if (specs.classic()) Retro.bar(g,8,5,416,26,0xff579cff,0xff144ac2);
        else g.fill(8,5,416,26,0xff242c45);
        if (previewTheme>=0) { renderThemes(g,mx,my); return; }
        g.text(font,font.plainSubstrByWidth(label("settings"),75),15,12,WHITE,false);
        if (!guest) {
            g.fill(92,8,148,24,hoverRect(mx,my,92,8,56,16)?0xff5372aa:0xff3854ae);
            g.text(font,ui("wizard"),97,12,WHITE,false);
        }
        g.text(font,ui("wallTitle"),153,12,WHITE,false);
        g.text(font,ui("accent"),18,34,prefs.color(),false);
        for (int i=0;i<DesktopPreferences.COLORS.length;i++) {
            int x=18+i%3*41,y=50+i/3*24;
            if (prefs.accent==i || hover==COLOR-i) g.fill(x,y,x+37,y+20,WHITE);
            g.fill(x+2,y+2,x+35,y+18,DesktopPreferences.COLORS[i]);
            if (prefs.accent==i) g.fill(x+15,y+7,x+22,y+13,INK);
        }
        for (int i=0;i<2;i++) {
            int y=104+i*26;
            boolean enabled=i==0?prefs.animations:prefs.quiet;
            g.fill(18,y,141,y+22,hover==ANIMATIONS-i?0xff343e60:0xff222a40);
            g.text(font,ui(i==0?"animations":"quiet"),23,y+7,WHITE,false);
            g.fill(119,y+6,136,y+16,enabled?prefs.color():0xff505973);
            int left=enabled?128:121;
            g.fill(left,y+8,left+6,y+14,INK);
        }
        g.text(font,ui("barTitle"),18,158,WHITE,false);
        for (int i=0;i<DesktopPreferences.BARS.length;i++) {
            int x=18+i%4*31,y=172+i/4*18;
            g.fill(x,y,x+28,y+15,prefs.taskbar==i?WHITE:hover==TASKBAR-i?prefs.color():0xff49536d);
            g.fill(x+1,y+1,x+27,y+14,i==0?0xff303b56:DesktopPreferences.BARS[i]);
            if (i==0) g.text(font,"OS",x+8,y+4,WHITE,false);
            else if (prefs.taskbar==i) g.fill(x+12,y+6,x+16,y+10,WHITE);
        }
        int tile=hover>=0?hover:prefs.wallpaper;
        String name=themeName(tile);
        if (guest) g.text(font,name,387-font.width(name),12,prefs.color(),false);
        else {
            boolean over=my>=8 && my<24;
            g.fill(230,8,292,24,over && mx>=230 && mx<292?0xff476697:0xff364362);
            g.text(font,ui("photoLast"),235,12,prefs.custom?prefs.color():WHITE,false);
            g.fill(295,8,390,24,over && mx>=295 && mx<390?0xff507beb:0xff3854ae);
            g.text(font,photo.busy()?"...":ui("photoPick"),301,12,WHITE,false);
        }
        g.fill(394,8,410,24,hover==CLOSE?0xffce435d:0xff39425f);
        g.text(font,"x",399,11,WHITE,false);
        for (int i=0;i<WALLS.size();i++) {
            int x=tileX(i), y=tileY(i);
            g.fill(x,y,x+80,y+47,!prefs.custom && i==prefs.wallpaper?prefs.color():hover==i?0xff97a5ff:0xff343d57);
            g.blit(RenderPipelines.GUI_TEXTURED,wallpaper(i),x+2,y+2,0f,0f,76,43,76,43);
        }
        g.fill(153,186,288,206,hover==SHORTCUTS?0xff343e60:0xff222a40);
        g.text(font,ui("iconsTitle"),160,192,WHITE,false);
        g.fill(258,190,282,202,prefs.shortcuts?0xff5964db:0xff505973);
        g.fill(294,186,405,206,mx>=294 && mx<405 && my>=186 && my<206?0xff5278be:0xff35549c);
        g.text(font,ui("themeStore"),301,192,WHITE,false);
        int knob=prefs.shortcuts?272:260;
        g.fill(knob,192,knob+8,200,WHITE);
        if (prefs.saveFailed || (!guest && photo.failed)) {
            g.fill(151,168,408,183,0xff401f31);
            g.text(font,prefs.saveFailed?label("save_failed"):ui("photoError"),155,171,0xffffbabb,false);
        }
    }

    private String ui(String key) { return Component.translatable("gui.pixelpc.fs."+key).getString(); }
    private void endSession() {
        welcome=null;
        previewTheme=-1;
        gallery.close();
        photo.close();
        if (tools!=null) tools.close();
        apps.removed();
        if (guest) {
            prefs=new DesktopPreferences(net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir().resolve("mine-os-desktop.properties"),specs.classic());
            DesktopAudio.set(prefs.output());
        }
    }
    private void lock(boolean quick) {
        menu=about=settings=false;
        profile.hide();
        endSession();
        apps=null;
        login.send(quick && signed?"lock":"switch");
    }

    private void retroClick(double x,double y) {
        if (apps.menuPageClick(x,y)) return;
        menu=false;
        if (x>=3 && x<141 && y>=72 && y<186) apps.launch((int)(y-72)/19);
        else if (x>=142 && x<265 && y>=55 && y<190) {
            switch ((int)(y-55)/27) {
                case 0 -> apps.openFiles();
                case 1 -> tools.toggleSearch();
                case 2 -> { apps.showDesktop(); settings=true; }
                case 3 -> about=true;
                case 4 -> lock(false);
            }
        } else if (x>=5 && x<266 && y>=191 && y<220) {
            switch ((int)(x-5)/87) {
                case 0 -> { if (signed) { apps.showDesktop(); profile.show(); } }
                case 1 -> { if (signed) lock(true); }
                case 2 -> onClose();
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (bios!=null && bios.open) {
            if (event.button()==0) bios.click((int)((event.x()-width/2.0)/scale()+W/2.0),(int)((event.y()-height/2.0)/scale()+120));
            return true;
        }
        if (age<READY) return false;
        if (phone!=null) {
            phone.click(event.x(),event.y(),width,height,event.button());
            return true;
        }
        double x=(event.x()-width/2.0)/scale()+W/2.0, y=(event.y()-height/2.0)/scale()+120;
        if (apps==null) {
            if (event.button()==0) login.click(x,y);
            return true;
        }
        if (welcome!=null) {
            if (event.button()==0) welcomeClick((int)x,(int)y);
            return true;
        }
        if (setup!=null) {
            if (event.button()==0 && setup.click(x,y)) setup=null;
            return true;
        }
        if (profile.open) {
            if (event.button()==0) profile.click(x,y);
            return true;
        }
        if (gallery.open) {
            if (event.button()==0 && gallery.click((int)x,(int)y,prefs,photo)) {
                gallery.close();
                settings=false;
            }
            return true;
        }
        if (settings) {
            if (event.button()!=0) return true;
            if (!guest && !photo.busy() && previewTheme<0 && x>=92 && x<148 && y>=8 && y<24) {
                settings=false;
                welcome=prefs.draft();
                return true;
            }
            if (previewTheme>=0) { themeClick(settingAt(x,y),x,y); return true; }
            if (x>=294 && x<405 && y>=186 && y<206) {
                if (!photo.busy()) previewTheme=prefs.wallpaper;
                return true;
            }
            if (!guest && x>=230 && x<390 && y>=8 && y<24) {
                if (x<292 || x>=295) photo.load(prefs,x>=295);
                return true;
            }
            int action=settingAt(x,y);
            if (action==CLOSE) settings=false;
            else if (action!=-1) {
                if (action==SHORTCUTS) prefs.shortcuts=!prefs.shortcuts;
                else if (action==ANIMATIONS) prefs.animations=!prefs.animations;
                else if (action==QUIET) prefs.quiet=!prefs.quiet;
                else if (action<=TASKBAR) prefs.taskbar=TASKBAR-action;
                else if (action<=COLOR) prefs.accent=COLOR-action;
                else {
                    if (photo.busy()) return true;
                    prefs.custom=false;
                    photo.failed=false;
                    prefs.wallpaper=action;
                }
                if (!guest) prefs.save();
            }
            return true;
        }
        if (apps.tasks.open) {
            if (event.button()==0) {
                int led=apps.tasks.lightClick((int)x,(int)y);
                if (led>=0) towerCommand("cooling","rgb"+led);
                else apps.tasks.click((int)x,(int)y);
            }
            return true;
        }
        if (event.button()==0 && x>=284 && x<377 && y>=BAR && y<H) {
            menu=about=false;
            apps.cancelDrag();
            tools.toggleTray(x<310?4:x<330?3:x<353?1:2);
            return true;
        }
        if (tools.active()) {
            if (event.button()==0) tools.click(x,y); else tools.close();
            return true;
        }
        if (!menu && !about && apps.previewHit(x,y)) {
            if (event.button()==0) apps.restorePreview();
            return true;
        }
        if (event.button()!=0) {
            if (menu || about) return false;
            if (event.button()==1 && y>=BAR && y<H && x>=0 && x<W) {
                apps.cancelDrag();
                apps.tasks.show();
                return true;
            }
            if (event.button()==2 && apps.tabClick(x,y,true)) return true;
            return apps.press(x,y,event.button());
        }
        if (x>=0 && x<58 && y>=BAR && y<H) { apps.cancelDrag(); about=false; menu=!menu; }
        else if (x>=377 && x<W && y>=BAR && y<H) { apps.cancelDrag(); menu=about=false; tools.calendar(); }
        else if (menu && specs.classic()) retroClick(x,y);
        else if (menu) {
            if (x>=3 && x<72 && y>=54 && y<70) { menu=false; tools.toggleSearch(); return true; }
            if (apps.menuPageClick(x,y)) return true;
            menu=false;
            if (signed && x>=2 && x<140 && y>=10 && y<30) {
                if (x<92) { apps.showDesktop(); profile.show(); }
                else lock(true);
            } else if (x>=2 && x<140 && y>=32 && y<52) {
                lock(false);
            } else if (x>=2 && x<140 && y>=72 && y<156) apps.launch((int)(y-72)/14);
            else if (x>=2 && x<140 && y>=158 && y<218) {
                if (y<178) {
                    apps.showDesktop();
                    settings=true;
                } else if (y<198) about=true;
                else onClose();
            }
        } else if (about) {
            if (x>=345 && x<361 && y>=24 && y<39) about=false;
            else if (x>=209 && x<338 && y>=23 && y<40) setup();
        } else apps.click(x,y,doubleClick);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event,double dx,double dy) {
        if (bios!=null && bios.open) return true;
        if (phone!=null) { phone.move(event.x(),event.y(),width,height); return true; }
        if (apps!=null && event.button()==0 && tools.tray.drag((event.x()-width/2.0)/scale()+W/2.0)) return true;
        if (apps!=null && !apps.tasks.open && setup==null && welcome==null && !menu && !about && !settings && !profile.open && !tools.active() && event.button()==0
                && apps.drag((event.x()-width/2.0)/scale()+W/2.0,(event.y()-height/2.0)/scale()+120)) return true;
        return super.mouseDragged(event,dx,dy);
    }

    @Override
    public void mouseMoved(double x,double y) {
        if (bios!=null && bios.open) return;
        if (phone!=null) { phone.move(x,y,width,height); return; }
        if (apps!=null && !apps.tasks.open && setup==null && welcome==null && !menu && !about && !settings && !profile.open && !tools.active()) apps.move((x-width/2.0)/scale()+W/2.0,(y-height/2.0)/scale()+120);
    }

    @Override
    public boolean keyReleased(KeyEvent e) {
        if (phone!=null) { phone.keyUp(e); return true; }
        if (apps!=null && tools.active() && e.key()<340) return true;
        return (apps!=null && apps.keyUp(e)) || super.keyReleased(e);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (bios!=null && (bios.open || event.key()==295 || (age<READY && event.key()==261)) && bios.key(event.key())) return true;
        if (phone!=null) {
            if (!phone.key(event)) onClose();
            return true;
        }
        if (welcome!=null) {
            if (event.key()==256) welcomeClick(62,188);
            else if (event.key()==257 || event.key()==335) welcomeClick(315,188);
            else if (event.key()==263 && welcome.step>0) welcomeClick(235,188);
            return true;
        }
        if (gallery.open) {
            if (event.key()==256) { gallery.close(); settings=false; }
            else if (event.key()==263 || event.key()==262) gallery.step(event.key()==263?-1:1);
            return true;
        }
        if (previewTheme>=0) {
            if (event.key()==256) previewTheme=-1;
            else if (event.key()==257) themeClick(-1,20,133);
            else if (event.key()==263 || event.key()==262)
                previewTheme=Math.floorMod(previewTheme+(event.key()==263?-1:1),WALLS.size());
            return true;
        }
        if (setup!=null) {
            if (event.key()==256 && setup.back()) setup=null;
            return true;
        }
        if (apps!=null && age>=READY && apps.tasks.open) {
            apps.tasks.key(event.key());
            return true;
        }
        if (apps!=null && age>=READY && !profile.open && event.key()==256 && (event.modifiers()&3)==3) {
            menu=about=settings=false;
            tools.close();
            apps.cancelDrag();
            apps.tasks.show();
            return true;
        }
        if (apps!=null && age>=READY && !profile.open && event.key()==73 && (event.modifiers()&2)!=0) {
            setup();
            return true;
        }
        if (apps==null && event.key()==256 && login.escape()) return true;
        if (apps==null && event.key()!=256) {
            if (age>=READY) login.key(event);
            return true;
        }
        if (apps!=null && (event.modifiers()&2)!=0 && event.key()==76) { lock(true); return true; }
        if (profile.open) {
            if (event.key()==256) profile.hide(); else profile.key(event);
            return true;
        }
        if (apps!=null && (event.modifiers()&2)!=0 && event.key()==75) {
            menu=about=settings=false;
            tools.toggleSearch();
            return true;
        }
        if (apps!=null && (event.modifiers()&2)!=0 && event.key()==74) {
            menu=about=settings=false;
            tools.toggleTray(2);
            return true;
        }
        if (apps!=null && tools.active()) { tools.key(event); return true; }
        if (apps!=null && (event.modifiers()&2)!=0) {
            apps.cancelDrag();
            switch (event.key()) {
                case 32 -> { about=settings=false; menu=!menu; return true; }
                case 68 -> { menu=about=settings=false; apps.toggleDesktop(); return true; }
                case 69 -> { menu=about=settings=false; apps.openFiles(); return true; }
            }
        }
        if (event.key()==256 && (menu || about || settings)) {
            menu=about=settings=false;
            return true;
        }
        if (apps!=null && age>=READY && !menu && !about && !settings && apps.key(event)) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (bios!=null && bios.open) return true;
        if (phone!=null) { phone.type(event.codepointAsString()); return true; }
        if (welcome!=null) return true;
        if (setup!=null) return true;
        if (apps==null) {
            if (age>=READY) login.type(event.codepointAsString());
            return true;
        }
        if (tools.active()) { tools.type(event.codepointAsString()); return true; }
        if (profile.open) { profile.type(event.codepointAsString()); return true; }
        return age>=READY && !apps.tasks.open && !menu && !about && !settings && apps.type(event.codepointAsString());
    }

    @Override
    public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (bios!=null && bios.open) return true;
        if (phone!=null) { phone.scroll(x,y,width,height,vertical); return true; }
        if (welcome!=null) return true;
        if (gallery.open) { gallery.step(-(int)Math.signum(vertical)); return true; }
        if (apps==null || setup!=null) return true;
        if (apps.tasks.open) { apps.tasks.scroll(vertical); return true; }
        if (tools.active()) { tools.scroll(vertical); return true; }
        if (profile.open) { profile.scroll(vertical); return true; }
        if (menu) return apps.pageScroll(vertical);
        double dx=(x-width/2.0)/scale()+W/2.0,dy=(y-height/2.0)/scale()+120;
        return !about && !settings && (apps.previewHit(dx,dy) || apps.scroll(dx,dy,vertical));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (bios!=null && bios.open) return true;
        if (phone!=null) { phone.release(event.x(),event.y(),width,height,event.button()); return true; }
        if (apps!=null && event.button()==0) tools.tray.release();
        if (apps!=null) apps.release((event.x()-width/2.0)/scale()+W/2.0,(event.y()-height/2.0)/scale()+120,event.button());
        return super.mouseReleased(event);
    }

    @Override
    public void removed() {
        if (apps!=null) endSession();
        if (minecraft.getConnection()!=null) login.send("close");
        login.dispose();
        super.removed();
    }
}

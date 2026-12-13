package pixelpc.client;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import pixelpc.Hardware;

final class DesktopScreen extends Screen {
    private static final Identifier WALL = Identifier.fromNamespaceAndPath("pixelpc", "textures/gui/bliss.png");
    private static final Identifier AURORA = Identifier.fromNamespaceAndPath("pixelpc", "textures/gui/aurora.png");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final int W = 424, H = 240, BAR = 220;
    private static final int WHITE = 0xffffffff, INK = 0xff123669, MINT = 0xff78ffd1;
    private static final int READY = 88;
    private final BlockPos pos;
    final Apps apps;
    private int age;
    private boolean menu, about, settings;

    DesktopScreen(BlockPos pos, boolean coldBoot, java.util.UUID device, java.util.UUID account) {
        super(Component.literal("Mine-OS"));
        this.pos = pos;
        apps = new Apps(minecraft,pos,device,account);
        age = coldBoot ? 0 : READY;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (minecraft.level == null || minecraft.player == null
                || !minecraft.player.isWithinBlockInteractionRange(pos, 1.0)) {
            onClose();
            return;
        }
        var state = minecraft.level.getBlockState(pos);
        if (!Hardware.usable(state)) {
            onClose();
            return;
        }
        apps.tick();
        if (age < READY) {
            age++;
            float pitch = switch (age) {
                case 9 -> 1.8F;
                case 71 -> 0.75F;
                case 75 -> 1.0F;
                case 79 -> 1.25F;
                case 85 -> 1.5F;
                default -> 0;
            };
            if (pitch > 0) minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), pitch, 0.32F));
        }
    }

    private float scale() { return Math.min(width / (W+12f), height / (H+12f)); }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float dt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
        float s = scale();
        g.pose().pushMatrix();
        g.pose().translate((width-W*s)/2, (height-H*s)/2).scale(s, s);
        g.fill(-5,-5,W+5,H+6,0xff252933);
        g.fill(-4,-4,W+4,H+4,0xff545967);
        g.fill(-2,-2,W+2,H+2,0xff111521);
        g.fill(W-21, H+3, W-14, H+4, MINT);
        if (age < READY) {
            g.fill(0,0,W,H,0xff030913);
            g.pose().pushMatrix();
            g.pose().translate((W-320)/2f,0f);
            boot(g, age + dt);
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
            String[] tests = {"REDSTONE BUS", "64 MB RAM", "BLOCK DISPLAY", "DISK 0   MINE-OS"};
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
                centered(g, "Mine-OS", 120, WHITE);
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

    private void desktop(GuiGraphicsExtractor g, int mx, int my) {
        g.blit(RenderPipelines.GUI_TEXTURED,apps.prefs.aurora?AURORA:WALL,0,0,0f,0f,W,H,W,H);
        g.fill(0,BAR,W,H,0xff12182a);
        g.fill(0,BAR,W,BAR+2,0xff373f59);
        g.fill(0,BAR,58,H,menu || (mx>=0 && mx<58 && my>=BAR) ? 0xff5360bc : 0xff262f52);
        g.fill(0,BAR,58,BAR+2,0xff858cff);
        g.fill(6,226,16,235,0xffb57445);
        g.fill(6,225,16,229,0xffadf050);
        g.text(font,label("start"),21,226,WHITE);
        g.fill(W-47,BAR+1,W,H,0xff1e263b);
        g.fill(W-46,BAR+6,W-45,H-5,0xff434f68);
        g.text(font,LocalTime.now().format(CLOCK),W-38,226,WHITE,false);
        boolean overlay=menu || about || settings;
        apps.render(g,overlay?-1:mx,overlay?-1:my);
        if (settings) renderSettings(g,mx,my);
        if (about) {
            g.pose().pushMatrix();
            g.pose().translate(52,0);
            g.fill(62,82,258,152,0xff12182a);
            g.fill(64,98,256,150,0xfff4f2e7);
            g.text(font,"Mine-OS",68,86,WHITE);
            g.fill(242,84,255,96,0xffd7482e);
            g.text(font,"x",246,85,WHITE,false);
            centered(g,"Pixel PC   /   Mine-OS 0.14",108,INK);
            centered(g,label("power"),129,INK);
            g.pose().popMatrix();
        }
        if (menu) {
            g.fill(0,52,142,BAR,0xff12182a);
            g.text(font,"Mine-OS",8,59,WHITE);
            apps.launcher(g,mx,my);
            for (int i=0;i<3;i++) {
                int y=158+i*20;
                boolean hover=mx>=2 && mx<140 && my>=y && my<y+20;
                g.fill(2,y,140,y+20,hover ? 0xff5964db : 0xff202740);
                g.text(font,label(i==0 ? "settings" : i==1 ? "about" : "exit"),9,y+6,WHITE,false);
            }
        }
    }

    private static int settingAt(double x,double y) {
        if (x>=339 && x<355 && y>=29 && y<45) return 3;
        if (x>=80 && x<344 && y>=166 && y<186) return 2;
        if (y>=69 && y<158) {
            if (x>=80 && x<208) return 0;
            if (x>=216 && x<344) return 1;
        }
        return -1;
    }

    private void renderSettings(GuiGraphicsExtractor g,int mx,int my) {
        var prefs=apps.prefs;
        int hover=settingAt(mx,my);
        g.fill(69,29,361,199,0x66050914);
        g.fill(66,26,358,196,0xff141a2b);
        g.fill(66,26,358,48,0xff242c45);
        g.text(font,label("settings"),80,33,WHITE,false);
        g.fill(339,29,355,45,hover==3?0xffce435d:0xff39425f);
        g.text(font,"x",344,32,WHITE,false);
        g.text(font,label("wallpaper"),80,55,0xffc5ceef,false);
        for (int i=0;i<2;i++) {
            int x=80+136*i;
            boolean active=prefs.aurora==(i==1);
            g.fill(x,69,x+128,158,active?0xff8493ff:hover==i?0xff626f96:0xff343d57);
            g.fill(x+2,71,x+126,156,active?0xff323e74:0xff242c45);
            g.blit(RenderPipelines.GUI_TEXTURED,i==0?WALL:AURORA,x+2,71,0f,0f,124,70,124,70);
            g.text(font,label(i==0?"bliss":"aurora"),x+6,144,WHITE,false);
            if (active) g.fill(x+116,146,x+121,151,MINT);
        }
        g.fill(80,166,344,186,hover==2?0xff343e60:0xff222a40);
        g.text(font,label("shortcuts"),87,172,WHITE,false);
        g.fill(313,170,337,182,prefs.shortcuts?0xff5964db:0xff505973);
        int knob=prefs.shortcuts?327:315;
        g.fill(knob,172,knob+8,180,WHITE);
        if (prefs.saveFailed) g.text(font,label("save_failed"),80,199,0xffff9d9d);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (age<READY) return false;
        double x=(event.x()-width/2.0)/scale()+W/2.0, y=(event.y()-height/2.0)/scale()+120;
        if (settings) {
            if (event.button()!=0) return true;
            int action=settingAt(x,y);
            if (action==3) settings=false;
            else if (action>=0) {
                if (action==2) apps.prefs.shortcuts=!apps.prefs.shortcuts;
                else apps.prefs.aurora=action==1;
                apps.prefs.save();
            }
            return true;
        }
        if (event.button()!=0) {
            if (menu || about) return false;
            if (event.button()==2 && apps.tabClick(x,y,true)) return true;
            return apps.browserVisible() && apps.web.press(x,y,event.button());
        }
        if (x>=0 && x<58 && y>=BAR && y<H) { about=false; menu=!menu; }
        else if (menu) {
            menu=false;
            if (x>=2 && x<140 && y>=72 && y<156) apps.launch((int)(y-72)/14);
            else if (x>=2 && x<140 && y>=158 && y<218) {
                if (y<178) {
                    apps.showDesktop();
                    settings=true;
                } else if (y<198) about=true;
                else onClose();
            }
        } else if (about) {
            if (x>=294 && x<307 && y>=84 && y<96) about=false;
        } else apps.click(x,y);
        return true;
    }

    @Override
    public void mouseMoved(double x,double y) {
        if (!menu && !about && !settings && apps.browserVisible()) apps.web.move((x-width/2.0)/scale()+W/2.0,(y-height/2.0)/scale()+120);
    }

    @Override
    public boolean keyReleased(KeyEvent e) {
        return (apps.browserVisible() && apps.web.keyUp(e)) || super.keyReleased(e);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key()==256 && (menu || about || settings)) {
            menu=about=settings=false;
            return true;
        }
        if (age>=READY && !menu && !about && !settings && apps.key(event)) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return age>=READY && !menu && !about && !settings && apps.type(event.codepointAsString());
    }

    @Override
    public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        return !menu && !about && !settings && apps.scroll((x-width/2.0)/scale()+W/2.0,(y-height/2.0)/scale()+120,vertical);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (apps.browserVisible()) apps.web.release((event.x()-width/2.0)/scale()+W/2.0,(event.y()-height/2.0)/scale()+120,event.button());
        apps.panel.release();
        return super.mouseReleased(event);
    }

    @Override
    public void removed() {
        apps.removed();
        super.removed();
    }
}

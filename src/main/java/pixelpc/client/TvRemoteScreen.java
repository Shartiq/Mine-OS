package pixelpc.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import pixelpc.Control;
import pixelpc.TelevisionBlock;
import pixelpc.TvRemote;
import pixelpc.TvBulletin;

public final class TvRemoteScreen extends Screen {
    private static final int[] MELODY={0,7,12,16,14,7,4,7, -3,4,9,12,11,7,4,2,
        -5,2,7,11,9,2,0,2, -7,0,5,9,7,5,2,-1};
    private final BlockPos pos;
    private final boolean playback;
    private SimpleSoundInstance note;
    private long beat=-1;
    private int lastVolume=-1;
    private TvBulletin report;
    private int station,age;
    private long receivedAt;

    void receive(Control packet) {
        if (!playback || !packet.target().equals(Long.toString(pos.asLong()))) return;
        var data=TvBulletin.parse(packet.value());
        if (data!=null && data.channel()==station && minecraft.level!=null) {
            report=data;
            receivedAt=minecraft.level.getGameTime();
        }
    }

    private static String name(int channel) {
        return switch (channel) {
            case 1 -> "Minecord";
            case 2 -> "Pixel FM";
            default -> tr("tvCh"+channel);
        };
    }

    private TvRemoteScreen(BlockPos pos,boolean playback) {
        super(Component.translatable("item.pixelpc.tv_remote"));
        this.pos=pos;
        this.playback=playback;
    }

    public static void open(Minecraft mc,Control packet) {
        if (mc.level==null || mc.player==null) return;
        try {
            var pos=BlockPos.of(Long.parseLong(packet.target()));
            var screen=new TvRemoteScreen(pos,packet.action().equals("tvMusic"));
            if (screen.valid(mc)) mc.setScreen(screen);
        } catch (NumberFormatException ignored) {}
    }
    private boolean valid(Minecraft mc) {
        if (mc.player==null || mc.level==null || !mc.player.isAlive() || mc.player.isSpectator()) return false;
        var state=mc.level.getBlockState(pos);
        if (!(state.getBlock() instanceof TelevisionBlock)) return false;
        if (!playback) return TvRemote.aimed(mc.player,pos);
        return TelevisionBlock.isOn(state) && TelevisionBlock.channel(state)!=1
            && (mc.player.isWithinBlockInteractionRange(pos,1.0) || TvRemote.aimed(mc.player,pos));
    }
    private static String tr(String key) { return Component.translatable("gui.pixelpc."+key).getString(); }
    @Override public boolean isPauseScreen() { return false; }
    private void stopNote() {
        if (note!=null) minecraft.getSoundManager().stop(note);
        note=null;
    }
    @Override public void removed() { stopNote(); super.removed(); }
    @Override public void tick() {
        if (!valid(minecraft)) { onClose(); return; }
        var state=minecraft.level.getBlockState(pos);
        int channel=TelevisionBlock.channel(state);
        if (channel!=station) { station=channel; age=0; report=null; }
        if (playback && (station==3 || station==4)) {
            long elapsed=minecraft.level.getGameTime()-receivedAt;
            if (elapsed>220) report=null;
            if (age++%(report==null?20:100)==0 && ClientPlayNetworking.canSend(Control.TYPE))
                ClientPlayNetworking.send(new Control("tvReport",Long.toString(pos.asLong()),""));
        }
        if (!TelevisionBlock.isOn(state) || channel!=2) {
            stopNote();
            return;
        }
        int volume=state.getValue(TelevisionBlock.VOLUME);
        if (volume!=lastVolume || DesktopAudio.muted()) stopNote();
        lastVolume=volume;
        long now=minecraft.level.getGameTime()/5;
        if (now==beat) return;
        beat=now;
        stopNote();
        if (volume==0 || DesktopAudio.muted()) return;
        int semitones=MELODY[Math.floorMod(beat,MELODY.length)]-4;
        note=new SimpleSoundInstance(SoundEvents.NOTE_BLOCK_CHIME.value(),SoundSource.BLOCKS,
            .06f*volume*DesktopAudio.gain(),(float)Math.pow(2,semitones/12.0),
            SoundInstance.createUnseededRandom(),pos);
        minecraft.getSoundManager().play(note);
    }

    private record Key(String action,int x,int y,int w) {
        boolean hit(double px,double py) { return px>=x && px<x+w && py>=y && py<y+23; }
    }
    private static final Key[] KEYS={new Key("power",146,10,42),new Key("prev",12,84,86),new Key("channel",102,84,86),
        new Key("down",12,124,32),new Key("up",156,124,32),new Key("watch",12,156,86),new Key("games",102,156,86)};
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent key) {
        if ((key.key()>=262 && key.key()<=265) && valid(minecraft) && TvRemote.aimed(minecraft.player,pos)
                && ClientPlayNetworking.canSend(Control.TYPE)) {
            ClientPlayNetworking.send(new Control("tvRemote",Long.toString(pos.asLong()),switch (key.key()) {
                case 262 -> "channel"; case 263 -> "prev"; case 265 -> "up"; default -> "down";
            }));
            return true;
        }
        return super.keyPressed(key);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if (playback || e.button()!=0 || !valid(minecraft)) return true;
        for (var key:KEYS) if (key.hit(e.x()-width/2+100,e.y()-height/2+95)) {
            if (ClientPlayNetworking.canSend(Control.TYPE))
                ClientPlayNetworking.send(new Control("tvRemote",Long.toString(pos.asLong()),key.action));
            return true;
        }
        return true;
    }
    private void center(GuiGraphicsExtractor g,String s,int x,int y,int max,int color) {
        String fit=font.plainSubstrByWidth(s,max);
        g.text(font,fit,x-font.width(fit)/2,y,color,false);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt) {
        if (!valid(minecraft)) return;
        var state=minecraft.level.getBlockState(pos);
        int volume=state.getValue(TelevisionBlock.VOLUME);
        int channel=TelevisionBlock.channel(state);
        if (playback) {
            if (channel==2) drawMusic(g,volume);
            else TvPrograms.draw(g,font,width,height,channel,name(channel),minecraft.level.getGameTime(),receivedAt,
                report!=null && report.channel()==channel?report:null);
            return;
        }
        int x=width/2-100,y=height/2-95;
        boolean on=TelevisionBlock.isOn(state);
        g.fill(0,0,width,height,0x99050915);
        g.fill(x-1,y-1,x+201,y+191,0xff43526a);
        g.fill(x,y,x+200,y+190,0xff151e31);
        g.text(font,title.getString(),x+12,y+17,0xffe6f1ff,false);
        g.fill(x+12,y+40,x+188,y+77,0xff091021);
        center(g,on?"0"+channel+"   /   "+name(channel):tr("remoteOff"),x+100,y+47,166,0xff78ffd1);
        center(g,pos.toShortString(),x+100,y+62,166,0xff9aaac7);
        center(g,tr("remoteVolume")+"  "+volume*10+"%",x+100,y+111,174,0xffb3bfdc);
        for (int i=0;i<10;i++) g.fill(x+51+i*10,y+131,x+59+i*10,y+140,on && i<volume?0xff61e6c1:0xff35405b);
        for (var key:KEYS) {
            boolean power=key.action.equals("power");
            String label=switch(key.action) {
                case "power" -> tr(on?"remoteCut":"remoteOn");
                case "prev" -> "<  "+name(channel==1?5:channel-1);
                case "channel" -> name(channel%5+1)+"  >";
                case "down" -> "-";
                case "up" -> "+";
                case "games" -> tr("arcade.games");
                default -> tr("remoteWatch");
            };
            int bg=power?(on?0xffb73653:0xff177660):!on?0xff202939:key.action.equals("watch")?0xff505ed4:0xff35405b;
            g.fill(x+key.x,y+key.y,x+key.x+key.w,y+key.y+23,bg);
            if ((power || on) && key.hit(mx-x,my-y)) g.fill(x+key.x,y+key.y,x+key.x+key.w,y+key.y+23,0x30ffffff);
            center(g,label,x+key.x+key.w/2,y+key.y+7,key.w-4,power || on?0xffffffff:0xff74829b);
        }
    }
    private void drawMusic(GuiGraphicsExtractor g,int volume) {
        g.fill(0,0,width,height,0xff080d20);
        int cx=width/2,cy=height/2;
        long time=minecraft.level.getGameTime();
        center(g,"02   /   PIXEL FM",cx,cy-68,200,0xff76ffda);
        center(g,"Night Transit",cx,cy-48,200,0xffffffff);
        for (int i=0;i<32;i++) {
            double phase=time*.23+i*.51;
            int h=volume==0 || DesktopAudio.muted()?1:(int)(4+13*(1+Math.sin(phase))*Math.abs(Math.cos(i*.18-time*.08)));
            int x=cx-96+6*i;
            g.fill(x,cy-h,x+4,cy+h,i<16?0xff62e8bd:0xff8a94ff);
        }
        String keys=TvRemote.aimed(minecraft.player,pos)?"  ↑ ↓":"";
        center(g,tr("remoteVolume")+"  "+volume*10+"%"+keys+"    /    Esc",cx,cy+48,240,0xffb8c5e1);
    }
}

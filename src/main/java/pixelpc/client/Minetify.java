package pixelpc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

final class Minetify {
    private static final int GREEN=0xff56ed9f, WHITE=0xfff5fff9, GREY=0xffa4bdb4;
    private static final String[] TITLES={"After the Rain","Quartz Station","Lantern Grove"};
    private static final int[] COLORS={0xff55dbc2,0xffba99ff,0xffffba73};
    private static final int[][] RIFF={
        {7,10,14,-1,12,10,7,-1,5,7,10,12,14,-1,10,5},
        {3,7,12,15,10,-1,7,5,3,-1,8,12,15,12,7,-1},
        {12,16,19,-1,14,12,9,7,9,-1,12,14,16,14,-1,7}
    };
    private static final int[] SPEED={5,4,7};
    private static final int LENGTH=64;
    private final Minecraft mc;
    private int track, time;
    private boolean playing;

    Minetify(Minecraft mc) { this.mc=mc; }

    private float pitch(int note) { return (float)Math.pow(2,(note-12)/12.0); }
    private void select(int index) {
        track=Math.floorMod(index,TITLES.length);
        playing=true;
        time=0;
    }

    void tick() {
        if (!playing) return;
        int speed=SPEED[track];
        if (time%speed==0) {
            int step=time/speed;
            int offset=switch(step/16) { case 1 -> 3; case 2 -> -2; default -> 0; };
            int note=RIFF[track][step%16];
            var sounds=mc.getSoundManager();
            if (note>=0) sounds.play(SimpleSoundInstance.forUI(
                (track==1?SoundEvents.NOTE_BLOCK_CHIME:SoundEvents.NOTE_BLOCK_HARP).value(),
                pitch(note+offset),0.32F));
            if (step%4==0) sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(),
                pitch(7+offset+(step%8==0?0:5)),0.29F));
            if (step%4==2) sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(),1.4F,0.10F));
        }
        if (++time>=speed*LENGTH) select(track+1);
    }

    void click(double x,double y) {
        if (x>=71 && x<304 && y>=82 && y<157) {
            int i=(int)(y-82)/25;
            if (i==track) playing=!playing;
            else select(i);
        } else if (y>=177 && y<205) {
            if (x>=173 && x<202) playing=!playing;
            else if (x>=140 && x<170) select(track-1);
            else if (x>=205 && x<235) select(track+1);
        } else if (x>=75 && x<300 && y>=161 && y<174)
            time=(int)((x-75)*LENGTH/225)*SPEED[track];
    }

    private void cover(GuiGraphicsExtractor g,int x,int y,int size,int index) {
        g.fill(x,y,x+size,y+size,COLORS[index]);
        for(int i=0;i<7;i++) {
            int h=(int)(size*(0.34+0.19*Math.sin(i+index*2)));
            g.fill(x+i*size/7,y+size-h,x+(i+1)*size/7,y+size,0xff233745);
        }
        g.fill(x+size/2,y+size/6,x+size*3/4,y+size*5/12,WHITE);
    }

    private String clock(int ticks) { return "0:"+(ticks<200?"0":"")+ticks/20; }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        var f=mc.font;
        g.fill(64,25,311,211,0xff101d1b);
        g.fill(64,25,311,78,0xff183b34);
        cover(g,73,32,39,track);
        g.text(f,"MINE-OS   /   01",121,35,GREEN,false);
        g.text(f,TITLES[track],121,50,WHITE,false);
        g.text(f,"Block Sessions",121,63,GREY,false);
        for(int j=0;j<6;j++) {
            int h=playing?6+(int)(15*Math.abs(Math.sin(time*.12+j))):4;
            g.fill(269+5*j,65-h,272+5*j,65,GREEN);
        }
        for(int i=0;i<3;i++) {
            int y=82+i*25;
            if (mx>=71 && mx<304 && my>=y && my<y+25 || i==track) g.fill(71,y,304,y+24,0xff253e38);
            cover(g,75,y+3,18,i);
            g.text(f,TITLES[i],101,y+8,i==track?GREEN:WHITE,false);
            g.text(f,clock(SPEED[i]*LENGTH),271,y+8,GREY,false);
        }
        g.fill(75,166,300,169,0xff425451);
        g.fill(75,166,75+225*time/(SPEED[track]*LENGTH),169,GREEN);
        g.text(f,clock(time),76,185,GREY,false);
        g.text(f,clock(SPEED[track]*LENGTH),271,185,GREY,false);
        g.text(f,"|<",149,186,WHITE,false);
        g.text(f,">|",214,186,WHITE,false);
        g.fill(174,178,201,202,GREEN);
        if (playing) {
            g.fill(183,185,186,195,0xff13342c);
            g.fill(189,185,192,195,0xff13342c);
        } else for(int i=0;i<5;i++) g.fill(184+2*i,185+i,186+2*i,195-i,0xff13342c);
    }
}

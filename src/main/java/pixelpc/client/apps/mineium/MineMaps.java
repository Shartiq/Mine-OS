package pixelpc.client.apps.mineium;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

/** North-up local view. Never load extra chunks or query the server for terrain. */
final class MineMaps {
    private final int[] colors=new int[80*32];
    private int updated=-100,scale=1;
    void zoom(int delta) { scale=Math.clamp(scale+delta,1,4); updated=-100; }
    private void refresh(Minecraft mc,BlockPos center) {
        var world=mc.level;
        var pos=new BlockPos.MutableBlockPos();
        for (int row=0;row<32;row++) {
            int prior=0;
            for (int col=0;col<80;col++) {
                int x=center.getX()+(col-40)*scale,z=center.getZ()+(row-16)*scale;
                int rgb=0xff283954;
                pos.set(x,center.getY(),z);
                if (world.hasChunkAt(pos)) {
                    int h=world.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
                    pos.set(x,h,z);
                    int base=world.getBlockState(pos).getMapColor(world,pos).col;
                    if (base!=0) {
                        if (col>0 && h<prior) base=((base&0xfefefe)>>1)+((base&0xfcfcfc)>>2);
                        rgb=0xff000000|base;
                    }
                    prior=h;
                }
                colors[row*80+col]=rgb;
            }
        }
    }
    void draw(GuiGraphicsExtractor g,Minecraft mc,int tick) {
        if (mc.level==null || mc.player==null) return;
        var center=mc.player.blockPosition();
        if (tick-updated>=40) { refresh(mc,center); updated=tick; }
        g.fill(64,53,416,214,0xff142233);
        g.text(mc.font,"MineMaps",80,60,0xff86ffce,false);
        g.text(mc.font,"X "+center.getX()+"   Z "+center.getZ(),147,60,0xffffffff,false);
        g.text(mc.font,"1:"+scale,329,60,0xffadc5e2,false);
        for (int i=0;i<2;i++) {
            g.fill(361+21*i,56,379+21*i,71,0xff375776);
            g.text(mc.font,i==0?"-":"+",367+21*i,60,0xffffffff,false);
        }
        for (int row=0;row<32;row++) for (int col=0;col<80;) {
            int start=col,color=colors[row*80+col++];
            while (col<80 && colors[row*80+col]==color) col++;
            g.fill(80+4*start,75+4*row,80+4*col,79+4*row,color);
        }
        g.fill(84,79,96,91,0xff142233);
        g.text(mc.font,"N",87,81,0xffffffff,false);
        Services.pill(g,237,136,10,10,5,0xffffffff);
        Services.pill(g,239,138,6,6,3,0xff3264ee);
    }
}

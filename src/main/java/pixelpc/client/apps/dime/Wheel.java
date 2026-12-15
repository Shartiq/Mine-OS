package pixelpc.client.apps.dime;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import static pixelpc.Roulette.*;

final class Wheel {
    private static final double TAU=2*Math.PI, ARC=TAU/37;
    private static final int GOLD=0xffffce69, WHITE=0xfffaf6ed;
    private record Chip(long field,long value,int x,int y) {}
    private final List<Chip> chips=new ArrayList<>();
    private final Map<Long,Long> bets=new LinkedHashMap<>();
    private long total,start;
    private boolean spinning;
    private int number,beat;
    long total() { return total; }
    long amount(long field) { return bets.getOrDefault(field,0L); }
    void clear() { chips.clear(); bets.clear(); total=0; }
    void undo() {
        if (chips.isEmpty()) return;
        Chip c=chips.removeLast();
        long rest=amount(c.field)-c.value;
        if (rest==0) bets.remove(c.field); else bets.put(c.field,rest);
        total-=c.value;
    }
    String add(int x,int y,long value,long balance) {
        long field=at(x,y);
        if (field==0) return "";
        if (value>balance-total) return "low";
        if (chips.size()>=256 || amount(field)>999_999_999_999_999_999L-value) return "limit";
        chips.add(new Chip(field,value,x,y));
        bets.merge(field,value,Long::sum);
        total+=value;
        return "";
    }
    String ticket() {
        var out=new StringJoiner(",");
        bets.forEach((field,value)->out.add(FIELDS.indexOf(field)+":"+value));
        return out.toString();
    }

    // Board-local x, absolute y. A narrow band below the numbers selects streets.
    static long at(int x,int y) {
        if (x<0 || x>=316 || y<63 || y>=149) return 0;
        if (y>=134) return outside(x*6/316);
        if (y>=119) return range(1+12*(x*3/316),12);
        int u=x-20;
        if (u>=276) return y<111?column(3-(y-63)/16):0;
        int edge=(u+11)/23;
        boolean seam=u>=-2 && Math.abs(u-edge*23)<=2 && edge>=0 && edge<12;
        if (y>=111) {
            if (seam) return edge==0?range(0,4):range(edge*3-2,6);
            return u<0?0:range(1+u/23*3,3);
        }
        if (u<0 && !seam) return 1;
        int v=y-63;
        int top=3+3*(seam?edge:u/23);
        boolean across=Math.abs(v-16)<=2 || Math.abs(v-32)<=2;
        int n=top-(across?(v+8)/16:v/16);
        long field=1L<<n;
        if (across) field|=1L<<(n+1);
        if (seam) field|=edge==0?1:field>>3;
        return field;
    }

    static int color(int n) { return n==0?0xff147654:covers(RED,n)?0xffbd394b:0xff222536; }
    private static void cell(GuiGraphicsExtractor g,Font font,int x,int y,int w,int h,String label,int bg,boolean hot) {
        g.fill(x,y,x+w-1,y+h-1,hot?GOLD:bg);
        g.text(font,label,x+(w-font.width(label))/2,y+(h-9)/2,hot?0xff221628:WHITE,false);
    }
    void board(GuiGraphicsExtractor g,Font font,int x,long hot,String even,String odd,int winner) {
        g.fill(x,63,x+316,149,0xff488875);
        cell(g,font,x,63,20,48,"0",color(0),covers(hot,0));
        for (int i=0;i<36;i++) {
            int n=i+1,u=x+20+i/3*23,v=95-i%3*16;
            cell(g,font,u,v,23,16,""+n,color(n),covers(hot,n));
            if (n==winner) g.fill(u+2,v+13,u+20,v+15,GOLD);
        }
        if (winner==0) g.fill(x+2,108,x+17,110,GOLD);
        for (int i=0;i<12;i++) {
            int u=x+20+i*23;
            g.fill(u,111,u+22,118,0xff135545);
            g.fill(u+8,114,u+14,115,0xff91d4b0);
            g.fill(u-1,113,u+2,116,GOLD);
        }
        for (int i=0;i<3;i++) {
            cell(g,font,x+296,63+16*i,20,16,"2:1",0xff185944,hot==column(3-i));
            int u=(316*i+2)/3;
            cell(g,font,x+u,119,(316*(i+1)+2)/3-u,15,(1+12*i)+"–"+(12+12*i),0xff185944,hot==range(1+12*i,12));
        }
        String[] labels={"1–18",even,"◆","◆",odd,"19–36"};
        for (int i=0;i<6;i++) {
            int u=(316*i+5)/6;
            cell(g,font,x+u,134,(316*(i+1)+5)/6-u,15,labels[i],i==2?color(1):i==3?color(2):0xff15513f,hot==outside(i));
        }
        for (Chip chip:chips) {
            int u=x+Math.clamp(chip.x,3,312),v=Math.clamp(chip.y,66,145);
            g.fill(u-3,v-2,u+4,v+3,0xff713612);
            g.fill(u-2,v-3,u+3,v+4,GOLD);
            g.fill(u-1,v-1,u+2,v+2,0xff793c21);
        }
    }

    void begin(int result,boolean animate) {
        number=result;
        clear();
        spinning=animate;
        start=System.nanoTime();
        beat=0;
    }
    boolean moving() { return spinning; }
    private double elapsed() { return (System.nanoTime()-start)/1e9; }
    float tick() {
        if (!spinning) return 0;
        double t=elapsed();
        if (t>=3.7) { spinning=false; return 1.65f; }
        int next=(int)(16*(1-Math.pow(1-Math.min(t/3,1),2)));
        if (next==beat) return 0;
        beat=next;
        return .65f+next*.025f;
    }
    static double angle(int result,double t) {
        return (TAU*3-ARC*WHEEL.indexOf(result))*(1-Math.pow(1-t,3));
    }
    private static void disk(GuiGraphicsExtractor g,int x,int y,int r,int color) {
        for (int i=-r;i<=r;i++) {
            int w=(int)Math.sqrt(r*r-i*i);
            g.fill(x-w,y+i,x+w+1,y+i+1,color);
        }
    }
    void draw(GuiGraphicsExtractor g,Font font,int x) {
        double t=Math.min(1,elapsed()/3);
        double a=angle(number,t);
        int cx=x+69,cy=115;
        disk(g,cx,cy,63,0xff996036);
        disk(g,cx,cy,60,0xff3a2424);
        disk(g,cx,cy,54,GOLD);
        for (int i=0;i<37;i++) {
            int n=WHEEL.get(i);
            g.pose().pushMatrix();
            g.pose().translate(cx,cy);
            g.pose().rotate((float)(a+i*ARC));
            g.fill(-4,-53,4,-45,color(n));
            g.fill(-3,-45,3,-33,color(n));
            g.pose().translate(0,-50);
            g.pose().scale(.53f,.67f);
            g.text(font,""+n,-font.width(""+n)/2,-4,WHITE,false);
            g.pose().popMatrix();
        }
        disk(g,cx,cy,33,0xff754028);
        disk(g,cx,cy,29,0xff382436);
        for (int i=0;i<4;i++) {
            g.pose().pushMatrix();
            g.pose().translate(cx,cy);
            g.pose().rotate((float)(a+i*TAU/4));
            g.fill(-1,-21,1,0,GOLD);
            g.fill(-2,-23,2,-19,WHITE);
            g.pose().popMatrix();
        }
        disk(g,cx,cy,6,GOLD);
        double b=TAU*6*(1-t)*(1-t);
        double r=57-16*Math.clamp((t-.65)/.35,0,1);
        int u=cx+(int)Math.round(Math.sin(b)*r),v=cy-(int)Math.round(Math.cos(b)*r);
        disk(g,u,v,4,0x92000000);
        disk(g,u,v,3,WHITE);
        if (t==1) cell(g,font,x+152,104,72,26,""+number,color(number),false);
    }
}

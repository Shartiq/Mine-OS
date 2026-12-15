package pixelpc.client.apps.dime;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import pixelpc.Blackjack;

final class CardTable {
    record View(long stake,String player,String dealer,String outcome) {
        boolean open() { return outcome.equals("turn"); }
    }

    private static final int STEP=210;
    private static final int[][] SUIT={
        {10,31,31,14,4}, {4,14,31,14,4}, {4,14,31,27,4}, {14,14,31,27,4}
    };
    private View view;
    private int first,last,heard;
    private long start;

    View view() { return view; }
    boolean open() { return view!=null && view.open(); }
    void reset() { view=null; first=last=heard=0; }
    void update(View next,boolean animate) {
        if (next==null) { reset(); return; }
        if (next.equals(view) && !animate) return;
        // First four cards alternate. Then player draws, hole card flips, dealer draws.
        first=open()?view.player.length()+2:0;
        view=next;
        last=next.player.length()+2+(open()?0:next.dealer.length()-1);
        if (!animate) first=last;
        start=System.nanoTime();
        heard=first;
    }
    private double step() { return Math.min(last,first+(System.nanoTime()-start)/(STEP*1_000_000.0)); }
    boolean moving() { return step()<last; }
    float tick() {
        int now=(int)step();
        if (now<=heard) return 0;
        heard=now;
        if (now==last && !open()) return switch(view.outcome) {
            case "natural","win" -> 1.8f;
            case "push" -> 1.15f;
            default -> .62f;
        };
        return .9f+.07f*(now%4);
    }

    private void card(GuiGraphicsExtractor g,Font font,int x,int y,char face,double flip) {
        int inset=(int)(13*(1-Math.abs(2*flip-1)));
        int l=x+inset,r=x+28-inset;
        g.fill(l+1,y+2,r+1,y+39,0x66020b14);
        g.fill(l,y+1,r,y+37,0xffebe6d8);
        if (inset>1) return;
        if (face=='?') {
            g.fill(x+2,y+3,x+26,y+35,0xff513d9a);
            for (int i=0;i<5;i++) for (int j=0;j<7;j++) {
                int u=x+5+i*4,v=y+6+j*4;
                g.fill(u,v,u+2,v+2,(i+j)%2==0?0xffb09dff:0xff322565);
            }
            return;
        }
        int suit=Blackjack.suit(face),color=suit<2?0xffbd2944:0xff182238;
        String rank=Blackjack.rank(face);
        g.text(font,rank,x+3,y+4,color,false);
        g.text(font,rank,x+25-font.width(rank),y+26,color,false);
        for (int i=0;i<5;i++) for (int j=0;j<5;j++)
            if ((SUIT[suit][i]&(1<<j))!=0) g.fill(x+9+j*2,y+14+i*2,x+11+j*2,y+16+i*2,color);
    }

    void draw(GuiGraphicsExtractor g,Font font,int x,String dealer,String player) {
        g.fill(x,50,412,151,0xff786545);
        g.fill(x+1,51,411,150,0xff0e3936);
        g.fill(x+2,101,410,149,0xff104741);
        g.fill(x+7,100,406,101,0xff357166);
        double t=step();
        for (int side=0;side<2;side++) {
            boolean house=side==0;
            int y=55+side*49;
            g.text(font,house?dealer:player,x+9,y+5,0xffb1e4d3,false);
            String cards=view==null?"":house?view.dealer:view.player;
            int count=view==null?0:house?Math.max(2,cards.length()):cards.length();
            int stride=Math.min(32,(364-x-78)/Math.max(1,count-1));
            int shown=0;
            for (int i=0;i<count;i++) {
                int order=i<2?2*i+(house?1:0):house?view.player.length()+1+i:i+2;
                if (order>=t) continue;
                double travel=Math.min(1,t-order);
                int target=x+78+i*stride;
                int u=target+(int)((378-target)*Math.pow(1-travel,3));
                int v=y+(int)((54-y)*Math.pow(1-travel,2));
                double flip=house && i==1 && !open()?Math.clamp(t-view.player.length()-2,0,1):0;
                boolean hidden=house && i==1 && (open() || flip<.5);
                card(g,font,u,v,hidden?'?':cards.charAt(i),flip);
                if (!hidden && travel>=1) shown++;
            }
            String score=shown==0?"—":Integer.toString(Blackjack.score(cards.substring(0,shown)));
            g.text(font,score,x+10,y+21,score.equals("21")?0xffffd075:0xffffffff,false);
        }
        if (view==null) {
            card(g,font,x+88,55,'?',0);
            card(g,font,x+120,55,'?',0);
            g.text(font,"BLACKJACK   3:2",x+83,121,0xffe7c88c,false);
        }
    }

}

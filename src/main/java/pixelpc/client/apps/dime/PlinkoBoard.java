package pixelpc.client.apps.dime;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Plinko;

final class PlinkoBoard {
    private static final int STEP=165, INTRO=210;
    private static final int[] COLORS={0xff484176,0xff6251bd,0xff984ebd,0xffc04483,0xffb34c31};
    private long start;
    private int hit;
    private boolean moving,landed;
    private Plinko board=new Plinko(10,1,0);

    Plinko board() { return board; }
    boolean moving() { return moving; }
    boolean landed() { return landed; }
    void select(int rows,int risk) {
        if (moving) return;
        board=new Plinko(rows,risk,0);
        landed=false;
    }
    void begin(Plinko result,boolean animate) {
        board=result;
        start=System.nanoTime();
        hit=-1;
        moving=animate;
        landed=!animate;
    }
    private double progress() {
        return Math.min(board.rows(),((System.nanoTime()-start)/1_000_000.0-INTRO)/STEP);
    }
    float tick() {
        if (!moving) return 0;
        int row=(int)Math.floor(progress());
        if (row==board.rows()) {
            moving=false;
            landed=true;
            return board.factor(board.column(row))>=10?1.85f:.65f;
        }
        if (row<=hit) return 0;
        hit=row;
        return .75f+row*.055f;
    }
    private double center(int left,int row,int col) {
        return (left+412)/2.0+(col-row*.5)*(412-left)/(board.rows()+1);
    }
    private double height(int row) { return 77+73.0*row/board.rows(); }

    void render(GuiGraphicsExtractor g,int left) {
        int n=board.rows();
        double p=moving?progress():landed?n:-1;
        g.fill(left,68,412,153,0xff15192d);
        for (int r=0;r<n;r++) {
            int y=(int)Math.round(height(r))+3;
            for (int col=0;col<=r;col++) {
                int x=(int)Math.round(center(left,r,col));
                boolean touched=p>=r && board.column(r)==col;
                if (touched && moving && p-r<.65) g.fill(x-3,y-3,x+4,y+4,0x55ffca5e);
                g.fill(x-1,y-1,x+2,y+2,touched?0xffffcb58:0xff8596be);
                g.fill(x-1,y-1,x+1,y,0xfff4faff);
            }
        }
        double x=center(left,0,0),y=71;
        if (p<0) {
            if (moving) y+=6*Math.pow(1+p*STEP/INTRO,2);
        } else {
            int row=Math.min(n-1,(int)p);
            double u=p-row;
            double a=center(left,row,board.column(row));
            x=a+(center(left,row+1,board.column(row+1))-a)*u;
            y=height(row)+(height(row+1)-height(row))*u-17*u*(1-u);
        }
        int cx=(int)Math.round(x),cy=(int)Math.round(y);
        g.fill(cx-3,cy-3,cx+4,cy+4,0x52ff9a41);
        g.fill(cx-2,cy-1,cx+3,cy+2,0xffffa743);
        g.fill(cx-1,cy-2,cx+2,cy+3,0xffffcc59);
        g.fill(cx-1,cy-1,cx+1,cy+1,0xffffffff);
    }
    int binColor(int bin) {
        if (landed && bin==board.column(board.rows())) return 0xff12725e;
        int m=board.factor(bin);
        return COLORS[m>=50?4:m>=20?3:m>=10?2:m>=5?1:0];
    }
}

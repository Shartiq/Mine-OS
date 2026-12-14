package pixelpc;

import java.util.*;
import pixelpc.BankRules.Career;

// Deterministic puzzles. The server builds a fresh board and replays only legal moves.
public final class WorkShift {
    public static final int MAX_MOVES=210;
    public final Career role;
    public final int level,cols,rows,limit;
    private final int[] cells,target;
    private final StringBuilder moves=new StringBuilder();
    private int cursor,first=-1,second=-1,progress;
    private boolean failed,won;

    public WorkShift(Career role,int a,int b,long completed) {
        this.role=role;
        level=role.level(completed);
        var rng=new Random(98771L*(100*a+b)+role.ordinal()*691L+completed*31);
        int tier=(level-1)/3;
        cols=switch(role) {
            case courier -> 4+Math.min(2,tier);
            case archaeologist -> 4;
            case electrician -> level<6?3:4;
            case artist -> level<5?4:5;
            case mechanic -> 3;
            case sorter,musician -> 2;
            default -> throw new IllegalArgumentException("Not a board job");
        };
        rows=role==Career.archaeologist?2+tier:cols;
        int size=cols*rows;
        cells=new int[size];
        target=new int[switch(role) {
            case sorter -> 7+level;
            case musician -> 3+(level+1)/2;
            default -> size;
        }];
        limit=switch(role) {
            case courier -> size*3;
            case mechanic -> 60+level*6;
            case electrician -> size*3;
            case archaeologist -> size*4;
            case artist -> size*5;
            default -> target.length;
        };
        switch(role) {
            case courier -> carve(0,new boolean[size],rng);
            case electrician -> {
                Arrays.fill(cells,1);
                var order=new ArrayList<Integer>();
                for (int i=0;i<size;i++) order.add(i);
                Collections.shuffle(order,rng);
                for (int i=0;i<Math.min(size-1,level+1);i++) toggle(order.get(i));
                if (lit()==size) toggle(0);
            }
            case mechanic -> {
                for (int i=0;i<size;i++) cells[i]=target[i]=(i+1)%size;
                cursor=size-1;
                int last=-1;
                for (int i=0;i<3+level*2;i++) {
                    var options=neighbors(cursor);
                    options.remove(Integer.valueOf(last));
                    last=cursor;
                    slide(options.get(rng.nextInt(options.size())));
                }
            }
            case archaeologist -> {
                var tiles=new ArrayList<Integer>();
                for (int i=0;i<size;i++) tiles.add(i/2+1);
                Collections.shuffle(tiles,rng);
                for (int i=0;i<size;i++) target[i]=tiles.get(i);
            }
            case artist -> {
                for (int i=0;i<size;i++) target[i]=rng.nextInt(colors());
                target[rng.nextInt(size)]=1;
            }
            case musician,sorter -> {
                for (int i=0;i<target.length;i++) target[i]=rng.nextInt(4);
            }
            default -> throw new IllegalArgumentException();
        }
    }

    private List<Integer> neighbors(int index) {
        var result=new ArrayList<Integer>();
        if (index%cols>0) result.add(index-1);
        if (index%cols<cols-1) result.add(index+1);
        if (index>=cols) result.add(index-cols);
        if (index+cols<cells.length) result.add(index+cols);
        return result;
    }
    private void carve(int pos,boolean[] seen,Random rng) {
        seen[pos]=true;
        var next=neighbors(pos);
        Collections.shuffle(next,rng);
        for (int n:next) if (!seen[n]) {
            int out=n==pos-1?1:n==pos+1?2:n<pos?4:8;
            cells[pos]|=out;
            cells[n]|=switch(out) { case 1->2; case 2->1; case 4->8; default->4; };
            carve(n,seen,rng);
        }
    }
    private void toggle(int pos) {
        cells[pos]^=1;
        for (int n:neighbors(pos)) cells[n]^=1;
    }
    private int lit() { return Arrays.stream(cells).sum(); }
    private void slide(int pos) {
        cells[cursor]=cells[pos];
        cells[pos]=0;
        cursor=pos;
    }
    public int colors() { return level<4?3:4; }
    public int cell(int i) { return cells[i]; }
    public int goal(int i) { return target[i]; }
    public int length() { return target.length; }
    public int cursor() { return cursor; }
    public int progress() { return progress; }
    public int first() { return first; }
    public int second() { return second; }
    public boolean won() { return won; }
    public boolean failed() { return failed; }
    public String trace() { return moves.toString(); }
    public int used() { return moves.length(); }

    public boolean play(int i) {
        if (i<0 || i>=cells.length || won || failed) return false;
        switch(role) {
            case courier -> {
                if (!neighbors(cursor).contains(i)) return false;
                int bit=i==cursor-1?1:i==cursor+1?2:i<cursor?4:8;
                if ((cells[cursor]&bit)==0) return false;
                cursor=i;
                won=i==cells.length-1;
            }
            case mechanic -> {
                if (!neighbors(cursor).contains(i)) return false;
                slide(i);
                won=Arrays.equals(cells,target);
            }
            case electrician -> { toggle(i); won=lit()==cells.length; }
            case artist -> { cells[i]=(cells[i]+1)%colors(); won=Arrays.equals(cells,target); }
            case archaeologist -> {
                if (cells[i]!=0) return false;
                if (second!=-1) first=second=-1;
                if (first==i) return false;
                if (first<0) first=i;
                else if (target[first]==target[i]) {
                    cells[i]=cells[first]=target[i];
                    first=-1;
                    progress+=2;
                    won=progress==cells.length;
                } else second=i;
            }
            case sorter,musician -> {
                if (target[progress]!=i) failed=true;
                else won=++progress==target.length;
            }
            default -> throw new IllegalStateException();
        }
        moves.append(Character.forDigit(i,36));
        failed|=!won && moves.length()>=limit;
        return true;
    }

    boolean verify(String input) {
        if (input.isEmpty() || input.length()>limit || input.length()>MAX_MOVES) return false;
        for (int i=0;i<input.length();i++)
            if (!play(Character.digit(input.charAt(i),36))) return false;
        return won;
    }
}

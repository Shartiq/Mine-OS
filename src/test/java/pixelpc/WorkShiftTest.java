package pixelpc;

import java.util.*;
import pixelpc.BankRules.Career;

// Independent solvers exercise generated boards through the public move rules.
public class WorkShiftTest {
    private static final Map<String,Integer> slideBack=new HashMap<>();
    private static String swap(String s,int a,int b) {
        var chars=s.toCharArray();
        chars[a]=s.charAt(b);
        chars[b]=s.charAt(a);
        return new String(chars);
    }
    private static void solvePanel(WorkShift shift) {
        if (slideBack.isEmpty()) {
            var queue=new ArrayDeque<String>();
            queue.add("123456780");
            slideBack.put("123456780",-1);
            while (!queue.isEmpty()) {
                String s=queue.remove();
                int p=s.indexOf('0');
                for (int i=0;i<9;i++) if (Math.abs(p/3-i/3)+Math.abs(p%3-i%3)==1) {
                    String next=swap(s,p,i);
                    if (slideBack.putIfAbsent(next,p)==null) queue.add(next);
                }
            }
        }
        String s="";
        for (int i=0;i<9;i++) s+=shift.cell(i);
        while (!shift.won()) {
            int next=slideBack.get(s);
            s=swap(s,shift.cursor(),next);
            move(shift,next);
        }
    }
    private static void move(WorkShift g,int i) {
        if (!g.play(i)) throw new AssertionError(g.role+" illegal step "+i);
    }
    private static void courier(WorkShift g,boolean[] visited) {
        int p=g.cursor();
        visited[p]=true;
        int mask=1;
        for (int d:new int[]{-1,1,-g.cols,g.cols}) {
            if ((g.cell(p)&mask)!=0 && !visited[p+d]) {
                move(g,p+d);
                if (!g.won()) courier(g,visited);
                if (g.won()) return;
                move(g,p);
            }
            mask*=2;
        }
    }
    private static void lights(WorkShift g) {
        int n=g.cols*g.rows,missing=0;
        int[] changes=new int[n];
        for (int i=0;i<n;i++) {
            if (g.cell(i)==0) missing|=1<<i;
            for (int j=0;j<n;j++)
                if (Math.abs(i/g.cols-j/g.cols)+Math.abs(i%g.cols-j%g.cols)<=1) changes[i]|=1<<j;
        }
        for (int bits=1;bits<(1<<n);bits++) {
            int value=missing;
            for (int k=bits;k!=0;k&=k-1) value^=changes[Integer.numberOfTrailingZeros(k)];
            if (value==0) {
                for (int i=0;i<n;i++) if ((bits&(1<<i))!=0) move(g,i);
                return;
            }
        }
    }
    public static String solve(WorkShift g) {
        switch (g.role) {
            case courier -> courier(g,new boolean[g.length()]);
            case mechanic -> solvePanel(g);
            case electrician -> lights(g);
            case archaeologist -> {
                for (int i=0;i<g.length();i++) if (g.cell(i)==0) {
                    move(g,i);
                    for (int j=i+1;j<g.length();j++) if (g.goal(j)==g.goal(i)) { move(g,j); break; }
                }
            }
            case artist -> {
                for (int i=0;i<g.length();i++)
                    for (int j=0;j<g.goal(i);j++) move(g,i);
            }
            case musician,sorter -> {
                for (int i=0;i<g.length();i++) move(g,g.goal(i));
            }
            default -> throw new AssertionError();
        }
        if (!g.won() || g.failed()) throw new AssertionError("Unsolved "+g.role);
        return g.trace();
    }
    public static void main(String[] args) {
        int total=0;
        for (var career:Career.values()) if (career.interactive()) {
            for (int level=1;level<=10;level++) for (int i=0;i<20;i++) {
                int count=(level-1)*5;
                String trace=solve(new WorkShift(career,10+i,i*4,count));
                assert new WorkShift(career,10+i,i*4,count).verify(trace);
                assert !new WorkShift(career,10+i,i*4,count).verify(trace.substring(0,trace.length()-1));
                assert !new WorkShift(career,10+i,i*4,count).verify(trace+"0");
                assert !new WorkShift(career,10+i,i*4,count).verify("!");
                total++;
            }
        }
        System.out.println("Verified "+total+" boards across all levels and invalid move traces");
    }
}

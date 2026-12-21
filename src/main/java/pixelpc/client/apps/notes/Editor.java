package pixelpc.client.apps.notes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import pixelpc.Drive;

/** Document-local editing state. All mutations must first be accepted by Drive. */
final class Editor {
    static final int VISIBLE=13;
    record Line(int start,int end) {}
    private record State(String text,int anchor,int caret) {}
    private final ArrayDeque<State> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private final ToIntFunction<String> width;
    private final int maxWidth;
    final List<Line> lines=new ArrayList<>();
    private Drive drive;
    private String text="";
    private int document,goal=-1,preferred=-1;
    int anchor,caret,top;
    boolean dragging;

    final int visible;
    Editor(ToIntFunction<String> width,int maxWidth) { this(width,maxWidth,VISIBLE); }
    Editor(ToIntFunction<String> width,int maxWidth,int visible) {
        this.visible=visible;
        this.width=width;
        this.maxWidth=maxWidth;
    }
    void sync(Drive current) {
        if (drive==current && document==current.current() && text.equals(current.text)) return;
        drive=current;
        undo.clear();
        redo.clear();
        dragging=false;
        refresh(current.text.length(),current.text.length());
    }
    private void refresh(int a,int b) {
        document=drive.current();
        text=drive.text;
        anchor=a;
        caret=b;
        goal=preferred=-1;
        lines.clear();
        int start=0;
        for (int i=0;i<text.length();) {
            int next=text.offsetByCodePoints(i,1);
            if (text.charAt(i)=='\n') {
                lines.add(new Line(start,i));
                start=next;
            } else if (i>start && width.applyAsInt(text.substring(start,next))>maxWidth) {
                lines.add(new Line(start,i));
                start=i;
            }
            i=next;
        }
        lines.add(new Line(start,text.length()));
        reveal();
    }
    int row() {
        if (preferred>=0 && lines.get(preferred).end==caret) return preferred;
        for (int i=1;i<lines.size();i++) if (lines.get(i).start>caret) return i-1;
        return lines.size()-1;
    }
    private void reveal() {
        int r=row();
        top=Math.clamp(top,r-visible+1,r);
        scroll(0);
    }
    void scroll(int amount) { top=Math.clamp(top+amount,0,Math.max(0,lines.size()-visible)); }
    int start() { return Math.min(anchor,caret); }
    int end() { return Math.max(anchor,caret); }
    String selection() { return text.substring(start(),end()); }
    boolean canUndo() { return !undo.isEmpty() && !drive.readOnly(); }
    boolean canRedo() { return !redo.isEmpty() && !drive.readOnly(); }
    String line(Line line) { return text.substring(line.start,line.end); }
    int x(Line line,int index) {
        return width.applyAsInt(text.substring(line.start,Math.clamp(index,line.start,line.end)));
    }
    int hit(int r,int px) {
        Line line=lines.get(Math.clamp(r,0,lines.size()-1));
        for (int i=line.start;i<line.end;) {
            int next=text.offsetByCodePoints(i,1);
            if (2*px<x(line,i)+x(line,next)) return i;
            i=next;
        }
        return line.end;
    }
    void place(int position,boolean extend) {
        caret=position;
        if (!extend) anchor=position;
        goal=preferred=-1;
        reveal();
    }
    void point(int row,int px,boolean extend) {
        int r=Math.clamp(row,0,lines.size()-1);
        place(hit(r,px),extend);
        preferred=r;
        reveal();
    }
    void all() { anchor=0; place(text.length(),true); }
    private int step(int pos,int dir,boolean word) {
        if (dir<0 && pos==0 || dir>0 && pos==text.length()) return pos;
        if (!word) return text.offsetByCodePoints(pos,dir);
        if (dir<0) {
            while (pos>0 && Character.isWhitespace(text.codePointBefore(pos))) pos=text.offsetByCodePoints(pos,-1);
            while (pos>0 && !Character.isWhitespace(text.codePointBefore(pos))) pos=text.offsetByCodePoints(pos,-1);
        } else {
            while (pos<text.length() && !Character.isWhitespace(text.codePointAt(pos))) pos=text.offsetByCodePoints(pos,1);
            while (pos<text.length() && Character.isWhitespace(text.codePointAt(pos))) pos=text.offsetByCodePoints(pos,1);
        }
        return pos;
    }
    void navigate(int key,boolean shift,boolean ctrl) {
        int r=row();
        Line line=lines.get(r);
        switch (key) {
            case 263,262 -> {
                boolean left=key==263;
                int next=!shift && anchor!=caret?(left?start():end()):step(caret,left?-1:1,ctrl);
                place(next,shift);
            }
            case 268 -> place(ctrl?0:line.start,shift);
            case 269 -> { if (ctrl) place(text.length(),shift); else point(r,maxWidth,shift); }
            case 264,265,266,267 -> {
                int target=goal<0?x(line,caret):goal;
                int dy=switch(key) { case 264 -> 1; case 265 -> -1; case 266 -> -visible; default -> visible; };
                point(r+dy,target,shift);
                goal=target;
            }
        }
    }
    private State state() { return new State(text,anchor,caret); }
    private boolean apply(State next) {
        if (drive.readOnly()) return false;
        drive.edit(next.text);
        if (!drive.text.equals(next.text)) return false;
        refresh(next.anchor,next.caret);
        return true;
    }
    void history(boolean forward) {
        var src=forward?redo:undo;
        var dst=forward?undo:redo;
        State previous=state();
        if (!src.isEmpty() && apply(src.peek())) {
            src.pop();
            dst.push(previous);
        }
    }
    void erase(boolean back,boolean word) {
        int other=anchor==caret?step(caret,back?-1:1,word):anchor;
        replace(Math.min(caret,other),Math.max(caret,other),"");
    }
    void insert(String raw) {
        int room=Drive.LIMIT-text.length()+end()-start();
        StringBuilder value=new StringBuilder();
        String clean=raw.replace("\r\n","\n").replace('\r','\n');
        for (int i=0;i<clean.length() && value.length()<room;) {
            int cp=clean.codePointAt(i);
            i+=Character.charCount(cp);
            if (cp=='§' || Character.isISOControl(cp) && cp!='\n') continue;
            if (value.length()+Character.charCount(cp)>room) break;
            value.appendCodePoint(cp);
        }
        if (!value.isEmpty()) replace(start(),end(),value.toString());
    }
    private void replace(int a,int b,String value) {
        State previous=state();
        int pos=a+value.length();
        String result=text.substring(0,a)+value+text.substring(b);
        if (result.equals(text)) { place(pos,false); return; }
        if (apply(new State(result,pos,pos))) {
            undo.push(previous);
            if (undo.size()>64) undo.removeLast();
            redo.clear();
        }
    }
}

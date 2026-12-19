package pixelpc.client;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;

final class NotificationLog {
    record Notice(String title,String detail,String time,DesktopApp target,boolean fresh) {}
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    final ArrayList<Notice> items=new ArrayList<>();
    int unread,offset,ticks;
    boolean viewing,onlyNew;

    void post(String title,String detail,DesktopApp target) {
        items.addFirst(new Notice(title,detail,LocalTime.now().format(CLOCK),target,true));
        unread++;
        if (items.size()>32 && items.removeLast().fresh()) unread--;
        if (!viewing) ticks=65;
        else offset=0;
    }
    void open() { viewing=true; onlyNew=false; offset=ticks=0; }
    void filter() { onlyNew=!onlyNew; offset=0; }
    int count() { return onlyNew?unread:items.size(); }
    Notice at(int index) {
        for (var n:items) if ((!onlyNew || n.fresh()) && index--==0) return n;
        return null;
    }
    void read(Notice n) {
        int i=items.indexOf(n);
        if (i<0 || !n.fresh()) return;
        items.set(i,new Notice(n.title(),n.detail(),n.time(),n.target(),false));
        unread--;
        scroll(0);
    }
    void readAll() {
        for (var n:items) if (n.fresh()) read(n);
    }
    void dismiss(Notice n) {
        if (items.remove(n) && n.fresh()) unread--;
        scroll(0);
    }
    void clear() { items.clear(); offset=unread=ticks=0; }
    void scroll(int step) { offset=Math.clamp(offset+step,0,Math.max(0,count()-5)); }
}

package pixelpc.client;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;

final class NotificationLog {
    record Notice(String title,String detail,String time,DesktopApp target) {}
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    final ArrayList<Notice> items=new ArrayList<>();
    int unread,offset,ticks;
    boolean viewing;
    void post(String title,String detail,DesktopApp target) {
        String time=LocalTime.now().format(CLOCK);
        items.addFirst(new Notice(title,detail,time,target));
        if (items.size()>32) items.removeLast();
        if (!viewing) { unread=Math.min(items.size(),unread+1); ticks=65; }
        else offset=0;
    }
    void open() { viewing=true; offset=unread=ticks=0; }
    void clear() { items.clear(); offset=unread=ticks=0; }
    void scroll(int step) { offset=Math.clamp(offset+step,0,Math.max(0,items.size()-5)); }
}

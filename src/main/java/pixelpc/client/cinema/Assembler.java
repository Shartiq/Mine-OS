package pixelpc.client.cinema;

import pixelpc.cinema.CinemaMedia;

// Joins the parts of a video frame. Anything incomplete or out of order is dropped, and then only
// a key frame can start the picture again.
final class Assembler {
    record Frame(byte[] data,boolean key,long time) {}
    private byte[][] parts;
    private int sequence,filled,size,last=-1;
    private boolean key,broken=true;
    private long time;

    // True when the stream needs a new key frame.
    boolean broken() { return broken; }
    void reset() { parts=null; broken=true; last=-1; }

    Frame add(CinemaMedia m) {
        if (!m.valid() || !m.video()) return null;
        if (m.part()==0) {
            parts=new byte[m.parts()][];
            sequence=m.sequence();
            key=m.kind()==CinemaMedia.KEYFRAME;
            time=m.time();
            filled=size=0;
        } else if (parts==null || m.sequence()!=sequence || m.parts()!=parts.length || m.part()!=filled) {
            parts=null;
            broken=true;
            return null;
        }
        parts[m.part()]=m.data();
        filled++;
        size+=m.data().length;
        if (filled<parts.length) return null;
        var data=new byte[size];
        int offset=0;
        for (var p:parts) { System.arraycopy(p,0,data,offset,p.length); offset+=p.length; }
        parts=null;
        // A skipped number means that the server left frames out for a slow connection.
        if (!key && (broken || sequence!=last+1)) { broken=true; return null; }
        broken=false;
        last=sequence;
        return new Frame(data,key,time);
    }
}

package pixelpc.client.apps.minetify;

import java.util.*;
import pixelpc.TrackPacket;
import pixelpc.TrackStore;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.Component;

final class Releases {
    record Row(String id,String author,String title,boolean mine) {}
    final List<Row> rows=new ArrayList<>();
    int offset;
    String status="";
    private java.util.function.IntFunction<byte[]> upload;
    private int uploadSize;
    private java.util.concurrent.CompletableFuture<Boolean> studio;
    private Row selected;
    private byte[] received;
    private int position;
    private long timeout;
    private TrackPacket pending;
    static String tr(String key) { return Component.translatable("gui.pixelpc.mu."+key).getString(); }
    boolean busy() { return timeout!=0; }
    void reset() {
        if (studio!=null) studio.complete(false);
        studio=null;
        timeout=position=0;
        received=null;
        upload=null;
        pending=null;
        selected=null;
        status="";
    }
    void tick() {
        if (!busy()) return;
        if (System.nanoTime()>timeout || !ClientPlayNetworking.canSend(TrackPacket.TYPE)) {
            reset();
            status=tr("error");
        } else if (pending!=null) {
            ClientPlayNetworking.send(pending);
            pending=null;
        }
    }
    private void send(TrackPacket packet) {
        pending=packet;
        timeout=System.nanoTime()+15_000_000_000L;
        status="...";
    }
    void list() {
        reset();
        offset=0;
        rows.clear();
        send(new TrackPacket("list","",0));
    }
    void publish(String title,AudioTrack.DecoderTask source) {
        reset();
        upload=source::chunk;
        uploadSize=source.length*1600;
        send(new TrackPacket("put",title,uploadSize));
    }
    java.util.concurrent.CompletableFuture<Boolean> publishStudio(String title,byte[] pcm) {
        if (busy() || pcm.length==0 || pcm.length%1600!=0 || pcm.length>TrackStore.MAX)
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        reset();
        studio=new java.util.concurrent.CompletableFuture<>();
        uploadSize=pcm.length;
        upload=offset->Arrays.copyOfRange(pcm,offset,Math.min(offset+TrackStore.CHUNK,pcm.length));
        send(new TrackPacket("put",title,uploadSize));
        return studio;
    }
    void remove(Row row) { send(new TrackPacket("remove",row.id(),0)); }
    void play(Row row) {
        reset();
        selected=row;
        send(new TrackPacket("get",row.id(),0));
    }
    void receive(TrackPacket p,Minetify player) {
        if (!busy()) return;
        try {
            switch (p.action()) {
                case "clear" -> { offset=0; rows.clear(); }
                case "row" -> {
                    String[] parts=p.key().split("[|]",3);
                    if (parts.length==3 && rows.size()<32) rows.add(new Row(parts[0],parts[1],parts[2],p.offset()==1));
                }
                case "end" -> { reset(); if (rows.isEmpty()) status=tr("empty"); }
                case "saved" -> {
                    if (studio!=null) studio.complete(true);
                    list();
                }
                case "next" -> {
                    if (upload==null || p.offset()!=position || position>=uploadSize) throw new IllegalArgumentException();
                    byte[] data=upload.apply(position);
                    send(new TrackPacket("part","",position,data));
                    position+=data.length;
                    status=tr("sending")+" "+position*100/uploadSize+"%";
                }
                case "audio" -> {
                    int size=Integer.parseInt(p.key());
                    if (selected==null || p.offset()!=position || size<=0 || size>TrackStore.MAX || size%1600!=0 ||
                        p.data().length!=Math.min(TrackStore.CHUNK,size-position)) throw new IllegalArgumentException();
                    if (received==null) received=new byte[size];
                    if (received.length!=size) throw new IllegalArgumentException();
                    System.arraycopy(p.data(),0,received,position,p.data().length);
                    position+=p.data().length;
                    if (position==size) {
                        player.worldSong(selected,received);
                        reset();
                    } else {
                        send(new TrackPacket("more","",position));
                        status=tr("loading")+" "+position*100/size+"%";
                    }
                }
                default -> throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException ex) {
            reset();
            status=tr("error");
        }
    }
}

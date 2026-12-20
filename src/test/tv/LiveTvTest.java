package pixelpc;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;

final class TelevisionBlock {
    boolean on=true,music;
    static boolean acceptsCamera(ServerLevel level) {
        return level.block instanceof TelevisionBlock tv && tv.on && !tv.music;
    }
}

final class TvRemote {
    static boolean aimed(ServerPlayer player,BlockPos pos) { return pos.equals(player.aim); }
}

public final class LiveTvTest {
    private static String last(ServerPlayer p) { return ((Control)p.packets.getLast()).target(); }
    public static void main(String[] args) {
        var world=new ServerLevel();
        world.block=new TelevisionBlock();
        var host=new ServerPlayer(world);
        var a=new ServerPlayer(world);
        var b=new ServerPlayer(world);
        var outsider=new ServerPlayer(new ServerLevel());
        var pos=new BlockPos(-8,66,2);
        var target=Long.toString(pos.asLong());
        var frame=new VideoFrame(host.getUUID(),"call",new byte[VideoFrame.SIZE]);
        LiveTv.watch(a,pos);
        LiveTv.frame(host,frame);
        assert a.packets.size()==1 && ((Control)a.packets.getFirst()).action().equals("tvIdle");
        LiveTv.start(host,pos.offset(6,1,0),target);
        assert last(host).equals("tvMissing");
        LiveTv.start(host,pos.offset(6,0,0),target);
        assert last(host).equals("on");
        assert LiveTv.broadcasting(world,pos) && !LiveTv.broadcasting(world,pos.above());
        LiveTv.start(b,pos,target);
        assert last(b).equals("tvBusy");
        LiveTv.stop(b);
        LiveTv.watch(a,pos);
        LiveTv.watch(b,pos);
        LiveTv.watch(outsider,pos);
        var first=last(a);
        assert last(b).equals(first);
        var nearby=new ServerPlayer(world);
        var distant=new ServerPlayer(world);
        nearby.location=pos.getCenter().add(15,0,0);
        distant.location=pos.getCenter().add(17,0,0);
        world.nearby.add(nearby);
        world.nearby.add(distant);
        LiveTv.frame(host,frame);
        assert outsider.packets.isEmpty();
        assert distant.packets.isEmpty();
        assert nearby.packets.size()==1 && nearby.packets.getFirst().equals(new Control("tvGlow",target,"0"));
        world.time+=4;
        LiveTv.frame(host,frame);
        assert nearby.packets.size()==1;
        world.time++;
        LiveTv.frame(host,frame);
        assert nearby.packets.size()==2;
        assert nearby.packets.stream().allMatch(packet->packet instanceof Control);
        for (var viewer:new ServerPlayer[]{a,b}) {
            var sent=(VideoFrame)viewer.packets.getLast();
            assert sent.sender().toString().equals(first) && sent.channel().equals("!tv");
            assert sent.pixels()==frame.pixels();
        }
        LiveTv.leave(a,first);
        int before=a.packets.size();
        b.near=false;
        b.aim=pos;
        LiveTv.tick();
        LiveTv.frame(host,frame);
        assert b.packets.getLast() instanceof VideoFrame;
        b.aim=pos.above();
        LiveTv.tick();
        assert ((Control)b.packets.getLast()).action().equals("tvEnd");
        b.near=true;
        LiveTv.frame(host,frame);
        assert a.packets.size()==before;
        LiveTv.watch(b,pos);
        LiveTv.stop(host);
        assert nearby.packets.getLast().equals(new Control("tvGlow",target,Integer.toString(TvTint.STATIC)));
        assert ((Control)b.packets.getLast()).action().equals("tvEnd");
        before=b.packets.size();
        LiveTv.start(host,pos,target);
        LiveTv.frame(host,frame);
        assert b.packets.size()==before;
        LiveTv.watch(b,pos);
        assert !last(b).equals(first);
        LiveTv.leave(b,first);
        LiveTv.frame(host,frame);
        assert b.packets.getLast() instanceof VideoFrame;
        var tv=(TelevisionBlock)world.block;
        tv.on=false;
        LiveTv.powerOff(world,pos);
        assert last(host).equals("off");
        assert ((Control)b.packets.getLast()).action().equals("tvEnd");
        before=b.packets.size();
        LiveTv.start(host,pos,target);
        assert last(host).equals("tvMissing");
        LiveTv.watch(b,pos);
        tv.on=true;
        tv.music=true;
        LiveTv.start(host,pos,target);
        assert last(host).equals("tvMissing") && !LiveTv.broadcasting(world,pos);
        tv.music=false;
        LiveTv.frame(host,frame);
        assert b.packets.size()==before;
        LiveTv.start(host,pos,target);
        LiveTv.powerOff(world,pos.above());
        LiveTv.frame(host,frame);
        assert last(host).equals("on");
        assert b.packets.size()==before;
        world.block=null;
        LiveTv.tick();
        assert last(host).equals("off");
        world.block=new TelevisionBlock();
        LiveTv.start(host,pos,target);
        world.time+=60;
        LiveTv.tick();
        assert last(host).equals("off");
        LiveTv.start(host,pos,target);
        LiveTv.watch(a,pos);
        LiveTv.disconnect(host);
        assert ((Control)a.packets.getLast()).action().equals("tvEnd");
        LiveTv.clear();
        System.out.println("TV relay passed: range, two viewers, exclusive host, stop, timeout and disconnect");
    }
}

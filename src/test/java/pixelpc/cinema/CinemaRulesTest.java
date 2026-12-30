package pixelpc.cinema;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

// Rules of the projector cinema that need no running game: geometry of the screen, the saved state,
// both network messages, speaker roles, rate limits and the server settings.
public final class CinemaRulesTest {
    private static final Direction[] FACINGS={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final List<String> failures=new ArrayList<>();
    private static final Random random=new Random(26);

    // All groups run even when one check fails, so that a single run shows every problem.
    private static void check(boolean ok,String what) {
        if (ok) return;
        if (failures.size()<40) System.out.println("FAILED "+what);
        failures.add(what);
    }
    private static boolean near(double a,double b) { return Math.abs(a-b)<1e-9; }
    private static boolean near(Vec3 a,Vec3 b) { return near(a.x,b.x) && near(a.y,b.y) && near(a.z,b.z); }

    // ---------------------------------------------------------------- screen

    // Panels of a wall. The origin is its bottom left cell as seen by the audience.
    private static Set<BlockPos> wall(BlockPos origin,Direction facing,int width,int height) {
        var out=new HashSet<BlockPos>();
        for (int v=0;v<height;v++) for (int u=0;u<width;u++) out.add(at(origin,facing,u,v));
        return out;
    }
    private static BlockPos at(BlockPos origin,Direction facing,int u,int v) {
        // Written out by hand: someone who looks at a panel facing north looks south and has west on the right.
        return switch (facing) {
            case NORTH -> origin.offset(-u,v,0);
            case SOUTH -> origin.offset(u,v,0);
            case EAST -> origin.offset(0,v,-u);
            default -> origin.offset(0,v,u);
        };
    }

    private static void joining() {
        int[][] sizes={{1,1},{1,5},{5,1},{2,2},{3,2},{16,9},{20,12},{33,17},{64,36}};
        for (var origin:new BlockPos[]{new BlockPos(0,0,0),new BlockPos(-7,-60,13),new BlockPos(29_999_900,250,-29_999_900)}) for (var facing:FACINGS) for (var size:sizes) {
            var cells=wall(origin,facing,size[0],size[1]);
            var expected=new ScreenArea(origin,facing,size[0],size[1]);
            // Every panel of the screen leads to the same area; large walls are sampled.
            var starts=new ArrayList<>(cells);
            java.util.Collections.shuffle(starts,random);
            for (var start:starts.subList(0,Math.min(6,starts.size()))) {
                var found=ScreenArea.find(start,facing,cells::contains);
                check(expected.equals(found),"join "+size[0]+"x"+size[1]+" "+facing+" from "+start+": "+found);
            }
            for (var cell:cells) if (!expected.contains(cell)) { check(false,"contains "+cell+" "+expected); break; }
            check(!expected.contains(at(origin,facing,-1,0)) && !expected.contains(at(origin,facing,size[0],0)) && !expected.contains(at(origin,facing,0,-1))
                && !expected.contains(at(origin,facing,0,size[1])) && !expected.contains(origin.relative(facing)) && !expected.contains(origin.relative(facing.getOpposite())),
                "contains a neighbour "+expected);
        }
        check(ScreenArea.find(BlockPos.ZERO,Direction.NORTH,p->false)==null,"a missing panel has no area");
        check(ScreenArea.largest(Set.of(),Direction.NORTH)==null,"no panels, no area");
        // Panels in front of or behind the plane never join, even when they touch.
        for (var facing:FACINGS) {
            var cells=wall(BlockPos.ZERO,facing,3,2);
            cells.addAll(wall(BlockPos.ZERO.relative(facing),facing,5,4));
            check(new ScreenArea(BlockPos.ZERO,facing,3,2).equals(ScreenArea.find(BlockPos.ZERO,facing,cells::contains)),"two planes "+facing);
        }
    }

    private static void oversize() {
        for (var facing:FACINGS) for (var size:new int[][]{{65,36},{64,37},{70,40},{100,3},{3,50},{65,1},{1,37},{100,40}}) {
            var origin=new BlockPos(5,-20,9);
            var cells=wall(origin,facing,size[0],size[1]);
            int w=Math.min(size[0],ScreenArea.MAX_WIDTH),h=Math.min(size[1],ScreenArea.MAX_HEIGHT);
            for (var start:new BlockPos[]{origin,at(origin,facing,size[0]-1,size[1]-1),at(origin,facing,size[0]/2,size[1]/2)}) {
                var area=ScreenArea.find(start,facing,cells::contains);
                check(area!=null && area.width()==w && area.height()==h && cells.contains(area.corner()) && cells.contains(area.cell(w-1,h-1)),
                    "wall "+size[0]+"x"+size[1]+" "+facing+" from "+start+" must give "+w+"x"+h+": "+area);
            }
        }
        // A wall without end stops the search. The result is still a full rectangle of a legal size.
        int[] asked={0};
        var area=ScreenArea.find(BlockPos.ZERO,Direction.SOUTH,p->{ asked[0]++; return true; });
        check(area!=null && area.width()<=ScreenArea.MAX_WIDTH && area.height()<=ScreenArea.MAX_HEIGHT && area.contains(BlockPos.ZERO),"endless wall "+area);
        check(asked[0]<ScreenArea.MAX_CELLS*5,"endless wall looked at "+asked[0]+" blocks");
        // The worst shape for the grid: a staircase as long as the search allows.
        long begin=System.nanoTime();
        var stairs=ScreenArea.find(BlockPos.ZERO,Direction.NORTH,p->p.getZ()==0 && (p.getY()==-p.getX() || p.getY()==-p.getX()+1));
        check(stairs!=null && stairs.width()*stairs.height()==2,"staircase "+stairs);
        check(System.nanoTime()-begin<3_000_000_000L,"a staircase takes too long");
    }

    private static void shapes() {
        for (var facing:FACINGS) {
            var origin=new BlockPos(-3,70,8);
            // An L: a 6x3 foot with a 2x7 tower at its left side.
            var cells=wall(origin,facing,6,3);
            cells.addAll(wall(origin,facing,2,7));
            check(new ScreenArea(origin,facing,6,3).equals(ScreenArea.find(at(origin,facing,0,6),facing,cells::contains)),"L "+facing);
            // The same with a taller tower at the right side, which is larger than the foot.
            cells=wall(origin,facing,6,3);
            cells.addAll(wall(at(origin,facing,3,0),facing,3,8));
            check(new ScreenArea(at(origin,facing,3,0),facing,3,8).equals(ScreenArea.find(origin,facing,cells::contains)),"L with a tower "+facing);
            // A hole leaves the largest full part: 9x9 without its middle panel is 9x4.
            cells=wall(origin,facing,9,9);
            cells.remove(at(origin,facing,4,4));
            var area=ScreenArea.find(origin,facing,cells::contains);
            check(area!=null && area.width()*area.height()==36,"hole "+area);
            check(area!=null && cells.containsAll(wall(area.corner(),facing,area.width(),area.height())),"hole inside the picture "+area);
            // Panels that touch only at a corner are two screens.
            cells=wall(origin,facing,2,2);
            cells.addAll(wall(at(origin,facing,2,2),facing,5,5));
            check(new ScreenArea(origin,facing,2,2).equals(ScreenArea.find(origin,facing,cells::contains)),"diagonal neighbours "+facing);
        }
        // Random walls against the plain definition of the largest rectangle.
        for (int round=0;round<400;round++) {
            int h=1+random.nextInt(9),w=1+random.nextInt(9);
            var grid=new boolean[h][w];
            for (var row:grid) for (int u=0;u<w;u++) row[u]=random.nextInt(4)>0;
            int best=0;
            for (int v=0;v<h;v++) for (int u=0;u<w;u++) for (int b=v;b<h;b++) for (int a=u;a<w;a++) if (full(grid,u,v,a-u+1,b-v+1)) best=Math.max(best,(a-u+1)*(b-v+1));
            int[] r=ScreenArea.rectangle(grid);
            check(best==0?r==null:r!=null && r[2]*r[3]==best && full(grid,r[0],r[1],r[2],r[3]),"rectangle "+Arrays.toString(r)+" instead of "+best+" in "+Arrays.deepToString(grid));
        }
        check(ScreenArea.rectangle(new boolean[0][0])==null && ScreenArea.rectangle(new boolean[3][4])==null,"empty grids");
        var huge=new boolean[90][200];
        for (var row:huge) Arrays.fill(row,true);
        int[] r=ScreenArea.rectangle(huge);
        check(r!=null && r[2]==ScreenArea.MAX_WIDTH && r[3]==ScreenArea.MAX_HEIGHT && full(huge,r[0],r[1],r[2],r[3]),"rectangle is not limited "+Arrays.toString(r));
    }
    private static boolean full(boolean[][] grid,int u,int v,int w,int h) {
        if (u<0 || v<0 || w<1 || h<1 || v+h>grid.length || u+w>grid[0].length) return false;
        for (int y=v;y<v+h;y++) for (int x=u;x<u+w;x++) if (!grid[y][x]) return false;
        return true;
    }

    private static void geometry() {
        check(ScreenArea.right(Direction.NORTH)==Direction.WEST && ScreenArea.right(Direction.SOUTH)==Direction.EAST
            && ScreenArea.right(Direction.EAST)==Direction.NORTH && ScreenArea.right(Direction.WEST)==Direction.SOUTH,"right side of the audience");
        var corner=new BlockPos(10,64,-20);
        // The cloth is a pixel in front of the wall behind the panel, like the block shape.
        double d=ScreenArea.DEPTH;
        check(near(new ScreenArea(corner,Direction.NORTH,4,3).point(0,0),new Vec3(11,64,-19-d)),"corner north");
        check(near(new ScreenArea(corner,Direction.SOUTH,4,3).point(0,0),new Vec3(10,64,-20+d)),"corner south");
        check(near(new ScreenArea(corner,Direction.EAST,4,3).point(0,0),new Vec3(10+d,64,-19)),"corner east");
        check(near(new ScreenArea(corner,Direction.WEST,4,3).point(0,0),new Vec3(11-d,64,-20)),"corner west");
        for (var facing:FACINGS) for (var size:new int[][]{{1,1},{3,2},{16,9},{64,36}}) {
            var area=new ScreenArea(corner,facing,size[0],size[1]);
            var side=ScreenArea.right(facing);
            for (int u=0;u<size[0];u+=3) for (int v=0;v<size[1];v+=3) {
                check(area.cell(u,v).equals(at(corner,facing,u,v)),"cell "+u+" "+v+" "+area);
                // The middle of a cell on the cloth lies in the block of that cell.
                check(BlockPos.containing(area.point(u+.5,v+.5)).equals(area.cell(u,v)),"point "+u+" "+v+" "+area);
            }
            var step=area.point(1,2).subtract(area.point(0,0));
            check(near(step,new Vec3(side.getStepX(),2,side.getStepZ())),"axes "+area+" "+step);
            check(near(area.center(),area.point(size[0]/2.0,size[1]/2.0)),"center "+area);
            var box=area.bounds();
            for (var p:new Vec3[]{area.point(0,0),area.point(size[0],0),area.point(0,size[1]),area.point(size[0],size[1]),area.center()}) check(box.contains(p),"bounds without "+p+" "+area);
            check(near(box.getYsize(),size[1]+.2) && near(Math.max(box.getXsize(),box.getZsize()),size[0]+.2) && near(Math.min(box.getXsize(),box.getZsize()),.2),"bounds "+box+" "+area);
            var front=new Vec3(facing.getStepX(),0,facing.getStepZ());
            var edge=area.point(0,size[1]);
            check(area.inFront(edge.add(front.scale(.5))) && area.inFront(edge.add(front.scale(80)).add(0,-200,0)),"audience side "+area);
            check(!area.inFront(area.center()) && !area.inFront(edge.subtract(front.scale(.5))) && !area.inFront(edge.subtract(front.scale(80))),"back side "+area);
        }
    }

    // ---------------------------------------------------------------- state

    private static CinemaState sample() {
        var s=new CinemaState();
        s.owner=new UUID(random.nextLong(),random.nextLong());
        s.ownerName="Игрок_1";
        s.access=pick(CinemaState.Access.values());
        for (int i=random.nextInt(CinemaState.MAX_GUESTS+1);i>0;i--) s.guests.put(new UUID(random.nextLong(),random.nextLong()),"guest"+i);
        if (random.nextInt(4)>0) s.screen=new ScreenArea(new BlockPos(random.nextInt(60_000_000)-30_000_000,random.nextInt(384)-64,random.nextInt(60_000_000)-30_000_000),
            pick(FACINGS),1+random.nextInt(ScreenArea.MAX_WIDTH),1+random.nextInt(ScreenArea.MAX_HEIGHT));
        for (int i=random.nextInt(CinemaState.MAX_SPEAKERS+1);i>0;i--) s.speakers.add(new CinemaState.Speaker(new BlockPos(i*3,-60+i,-i),pick(Channel.values()),random.nextInt(201)));
        s.quality=pick(CinemaState.Quality.values());
        s.fit=pick(CinemaState.Fit.values());
        s.brightness=20+random.nextInt(131);
        s.volume=random.nextInt(101);
        s.bass=random.nextInt(201);
        s.surround=random.nextInt(201);
        s.beam=random.nextBoolean();
        s.surroundMix=random.nextBoolean();
        s.stream=random.nextInt();
        s.host=random.nextBoolean()?null:new UUID(random.nextLong(),random.nextLong());
        s.hostName="Ведущий 🎬";
        s.paused=random.nextBoolean();
        return s;
    }
    private static <T> T pick(T[] values) { return values[random.nextInt(values.length)]; }

    private static List<Object> saved(CinemaState s) {
        return Arrays.asList(s.owner,s.ownerName,s.access,List.copyOf(s.guests.entrySet()),s.screen,s.speakers,s.quality,s.fit,s.brightness,s.volume,s.bass,s.surround,s.beam,s.surroundMix);
    }
    private static List<Object> live(CinemaState s) { return Arrays.asList(s.stream,s.host,s.hostName,s.paused); }
    // What every reader relies on, whatever was in the text.
    private static boolean sane(CinemaState s) {
        return s!=null && s.ownerName!=null && s.hostName!=null && s.access!=null && s.quality!=null && s.fit!=null && s.guests.size()<=CinemaState.MAX_GUESTS && !s.guests.containsKey(null)
            && s.speakers.size()<=CinemaState.MAX_SPEAKERS && s.speakers.stream().allMatch(x->x.pos()!=null && x.channel()!=null && x.volume()>=0 && x.volume()<=200)
            && (s.screen==null || s.screen.facing().getAxis().isHorizontal() && s.screen.width()>0 && s.screen.height()>0 && s.screen.width()<=ScreenArea.MAX_WIDTH && s.screen.height()<=ScreenArea.MAX_HEIGHT)
            && s.brightness>=0 && s.brightness<=150 && s.volume>=0 && s.volume<=100 && s.bass>=0 && s.bass<=200 && s.surround>=0 && s.surround<=200;
    }
    // Never throws, or the chunk with the projector could not be loaded.
    private static CinemaState decode(String text) {
        try {
            var s=CinemaState.decode(text);
            check(sane(s),"decoded state is out of its limits: "+text);
            return s;
        } catch (RuntimeException | Error e) {
            check(false,"decode threw "+e+" for "+text);
            return new CinemaState();
        }
    }

    private static void state() {
        var fresh=new CinemaState();
        check(saved(decode("")).equals(saved(fresh)) && saved(decode(fresh.encode(false))).equals(saved(fresh)) && live(decode(fresh.encode(true))).equals(live(fresh)),"empty state");
        for (int i=0;i<500;i++) {
            var s=sample();
            var full=decode(s.encode(true));
            check(saved(full).equals(saved(s)) && live(full).equals(live(s)),"round trip with a show");
            var world=decode(s.encode(false));
            check(saved(world).equals(saved(s)),"round trip of the save");
            check(live(world).equals(live(fresh)),"a save must not hold the show");
        }
        // The full lists fit.
        var s=sample();
        s.guests.clear();
        s.speakers.clear();
        for (int i=0;i<CinemaState.MAX_GUESTS;i++) s.guests.put(new UUID(1,i+1),"g"+i);
        for (int i=0;i<CinemaState.MAX_SPEAKERS;i++) s.speakers.add(new CinemaState.Speaker(new BlockPos(i,i,i),Channel.MONO,200));
        s.screen=new ScreenArea(new BlockPos(1,2,3),Direction.WEST,ScreenArea.MAX_WIDTH,ScreenArea.MAX_HEIGHT);
        check(saved(decode(s.encode(true))).equals(saved(s)),"largest state");
        // More speakers than allowed are cut, and longer names than allowed do not break the rest.
        for (int i=0;i<60;i++) s.speakers.add(new CinemaState.Speaker(new BlockPos(9,i,9),Channel.SUB,1));
        check(decode(s.encode(true)).speakers.size()==CinemaState.MAX_SPEAKERS,"speaker limit");
        s=sample();
        s.ownerName="x".repeat(70_000);
        var cut=decode(s.encode(true));
        check(cut.ownerName.length()<=2048 && s.ownerName.startsWith(cut.ownerName) && live(cut).equals(live(s)),"long name");
        // Single bytes that stand for a size or a choice.
        check(CinemaState.Quality.of(-1)==CinemaState.Quality.AUTO && CinemaState.Quality.of(99)==CinemaState.Quality.AUTO && CinemaState.Fit.of(-1)==CinemaState.Fit.KEEP
            && CinemaState.Fit.of(3)==CinemaState.Fit.KEEP && Channel.of(-5)==Channel.MONO && Channel.of(7)==Channel.MONO,"unknown choices");
        // An unknown access mode must be the strict one.
        check(CinemaState.Access.of(-1)==CinemaState.Access.OWNER && CinemaState.Access.of(3)==CinemaState.Access.OWNER,"unknown access");
    }

    private static void damage() {
        for (var text:new String[]{"?","====","AQ","AQ==","!!!!","AQAA","\u0000","кино","A".repeat(100_000)," AQAA ","AQ==\n"}) decode(text);
        for (int round=0;round<60;round++) {
            var bytes=Base64.getDecoder().decode(sample().encode(true));
            // Cut at every length.
            for (int n=0;n<bytes.length;n+=round<4?1:7) decode(Base64.getEncoder().encodeToString(Arrays.copyOf(bytes,n)));
            // Wrong bytes at random places, with the version byte left alone.
            for (int k=0;k<200;k++) {
                var bad=bytes.clone();
                for (int i=1+random.nextInt(4);i>0;i--) bad[1+random.nextInt(bad.length-1)]=(byte)random.nextInt();
                decode(Base64.getEncoder().encodeToString(bad));
            }
        }
        for (int i=0;i<60_000;i++) {
            var noise=new byte[random.nextInt(i%50==0?5000:260)];
            random.nextBytes(noise);
            if (noise.length>0) noise[0]=1;
            decode(Base64.getEncoder().encodeToString(noise));
        }
        // Text that is not Base64 at all.
        for (int i=0;i<20_000;i++) {
            var noise=new char[random.nextInt(80)];
            for (int k=0;k<noise.length;k++) noise[k]=(char)random.nextInt(i%2==0?128:65536);
            decode(new String(noise));
        }
    }

    private static void rights() {
        var owner=UUID.randomUUID();
        var guest=UUID.randomUUID();
        var stranger=UUID.randomUUID();
        var s=new CinemaState();
        s.owner=owner;
        s.guests.put(guest,"Guest");
        boolean[][] expected={{true,false,false},{true,true,false},{true,true,true}};
        for (var access:CinemaState.Access.values()) {
            s.access=access;
            var e=expected[access.ordinal()];
            check(s.mayRun(owner)==e[0] && s.mayRun(guest)==e[1] && s.mayRun(stranger)==e[2],"rights in the mode "+access);
            check(!s.mayRun(null),"nobody may run it in the mode "+access);
        }
        s.owner=null;
        s.access=CinemaState.Access.OWNER;
        check(!s.mayRun(owner) && !s.mayRun(null),"a projector without an owner gives no rights by itself");
        s.access=CinemaState.Access.GUESTS;
        s.guests.remove(guest);
        check(!s.mayRun(guest),"a removed guest keeps no rights");
    }

    // ---------------------------------------------------------------- network

    private static final com.sun.management.ThreadMXBean memory=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    private interface Reader { Object read(ByteBuf b); }

    // The network layer turns these into a closed connection. Everything else is a bug.
    private static Object read(Reader reader,byte[] bytes,String what) {
        var b=Unpooled.wrappedBuffer(bytes);
        try { return reader.read(b); }
        catch (DecoderException | IndexOutOfBoundsException refused) { return null; }
        catch (RuntimeException | Error e) { check(false,what+" threw "+e); return null; }
        finally { b.release(); }
    }
    private static CinemaMessage message(ByteBuf b) { return CinemaMessage.CODEC.decode(new RegistryFriendlyByteBuf(b,null)); }
    private static byte[] bytes(java.util.function.Consumer<ByteBuf> body) {
        var b=Unpooled.buffer();
        try {
            body.accept(b);
            var out=new byte[b.readableBytes()];
            b.readBytes(out);
            return out;
        } finally { b.release(); }
    }
    private static byte[] noise(int n) { var out=new byte[n]; random.nextBytes(out); return out; }

    private static void messages() {
        for (int size:new int[]{0,1,255,256,2300,CinemaMessage.LIMIT}) {
            var m=new CinemaMessage(CinemaMessage.TAKE,new BlockPos(-30_000_000,-64,29_999_999),noise(size));
            var wire=bytes(b->CinemaMessage.CODEC.encode(new RegistryFriendlyByteBuf(b,null),m));
            check(wire.length==11+size,"message length "+wire.length);
            var b=Unpooled.wrappedBuffer(wire);
            var back=message(b);
            check(back.op()==m.op() && back.pos().equals(m.pos()) && Arrays.equals(back.data(),m.data()) && !b.isReadable(),"message of "+size+" bytes");
            for (int cut=0;cut<wire.length;cut+=1+wire.length/60)
                check(read(CinemaRulesTest::message,Arrays.copyOf(wire,cut),"cut message")==null,"message cut to "+cut+" of "+wire.length+" bytes was accepted");
        }
        // Sizes over the limit are refused also when the bytes are really there. 65535 is -1 on the wire.
        for (int size:new int[]{CinemaMessage.LIMIT+1,32767,32768,65535})
            check(read(CinemaRulesTest::message,bytes(b->{ b.writeByte(1); b.writeLong(0); b.writeShort(size); b.writeZero(70_000); }),"large message")==null,"a message of "+size+" bytes was accepted");
        // Texts inside of a message.
        for (var text:new String[]{"","https://example.org/?q=кино","😀".repeat(300),"a".repeat(2048)}) {
            var m=CinemaMessage.of(CinemaMessage.INPUT,BlockPos.ZERO,b->CinemaMessage.text(b,text));
            check(CinemaMessage.text(m.body()).equals(text),"text "+text.length());
        }
        check(CinemaMessage.text(CinemaMessage.of(CinemaMessage.INPUT,BlockPos.ZERO,b->CinemaMessage.text(b,"b".repeat(9000))).body()).equals("b".repeat(2048)),"long text is cut");
        for (int size:new int[]{2049,32768,65535}) {
            var b=Unpooled.wrappedBuffer(bytes(x->{ x.writeShort(size); x.writeZero(70_000); }));
            // The server catches these two around every message.
            try { CinemaMessage.text(b); check(false,"a text of "+size+" bytes was accepted"); }
            catch (IllegalArgumentException | IndexOutOfBoundsException refused) { /* Expected. */ }
        }
        check(CinemaMessage.of(CinemaMessage.OPEN,BlockPos.ZERO).data().length==0,"message without data");
        fuzz(CinemaRulesTest::message,11,9,"message",o->((CinemaMessage)o).data().length<=CinemaMessage.LIMIT);
        starve(CinemaRulesTest::message,b->{ b.writeByte(1); b.writeLong(0); b.writeShort(65535); },"message");
    }

    private static CinemaMedia media(byte kind,int part,int parts,int size) { return new CinemaMedia(7,kind,-3,Long.MIN_VALUE,(short)part,(short)parts,noise(size)); }

    private static void media() {
        for (int size:new int[]{0,1,4096,CinemaMedia.PART}) {
            var m=media(CinemaMedia.KEYFRAME,95,96,size);
            var wire=bytes(b->CinemaMedia.write(b,m));
            check(wire.length==23+size,"media length "+wire.length);
            var b=Unpooled.wrappedBuffer(wire);
            var back=CinemaMedia.read(b);
            check(back.stream()==7 && back.kind()==m.kind() && back.sequence()==-3 && back.time()==Long.MIN_VALUE && back.part()==95 && back.parts()==96 && Arrays.equals(back.data(),m.data()) && !b.isReadable(),
                "media of "+size+" bytes");
            for (int cut=0;cut<wire.length;cut+=1+wire.length/60) check(read(CinemaMedia::read,Arrays.copyOf(wire,cut),"cut media")==null,"media cut to "+cut+" of "+wire.length+" bytes was accepted");
        }
        // The same bytes through the registered codec.
        var one=media(CinemaMedia.AUDIO,0,1,300);
        var wire=bytes(b->CinemaMedia.CODEC.encode(new RegistryFriendlyByteBuf(b,null),one));
        check(Arrays.equals(wire,bytes(b->CinemaMedia.write(b,one))) && Arrays.equals(CinemaMedia.CODEC.decode(new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(wire),null)).data(),one.data()),"media codec");
        for (int size:new int[]{CinemaMedia.PART+1,32767,32768,65535})
            check(read(CinemaMedia::read,bytes(b->{ b.writeZero(21); b.writeShort(size); b.writeZero(70_000); }),"large media")==null,"media of "+size+" bytes was accepted");
        // Below the limit of the game for packets of a client.
        check(CinemaMedia.PART+23<32767-64,"a part does not fit into a packet");

        for (byte kind:new byte[]{CinemaMedia.VIDEO,CinemaMedia.KEYFRAME}) {
            check(media(kind,0,1,1).valid() && media(kind,95,96,CinemaMedia.PART).valid() && media(kind,0,1,1).video(),"good picture "+kind);
            for (var bad:new int[][]{{0,0},{1,1},{-1,1},{-1,96},{0,-1},{0,97},{96,97},{96,96},{-32768,-32768},{32766,32767},{0,32767}}) check(!media(kind,bad[0],bad[1],10).valid(),"part "+bad[0]+" of "+bad[1]);
            check(!media(kind,0,1,0).valid(),"empty picture");
        }
        check(media(CinemaMedia.AUDIO,0,1,4096).valid() && !media(CinemaMedia.AUDIO,0,1,4097).valid() && !media(CinemaMedia.AUDIO,0,2,10).valid() && !media(CinemaMedia.AUDIO,0,1,0).valid(),"sound limits");
        check(media(CinemaMedia.POINTER,0,1,5).valid() && media(CinemaMedia.POINTER,0,1,16).valid() && !media(CinemaMedia.POINTER,0,1,17).valid() && !media(CinemaMedia.POINTER,0,2,5).valid(),"pointer limits");
        check(!media((byte)-1,0,1,10).valid() && !media((byte)4,0,1,10).valid() && !media((byte)127,0,1,10).valid(),"unknown kinds");
        check(!media(CinemaMedia.AUDIO,0,1,10).video() && !media(CinemaMedia.POINTER,0,1,10).video(),"sound is not a picture");
        fuzz(CinemaMedia::read,23,21,"media",o->((CinemaMedia)o).data().length<=CinemaMedia.PART);
        starve(CinemaMedia::read,b->{ b.writeZero(21); b.writeShort(CinemaMedia.PART); },"media");
    }

    // Random bytes: refused, or a message within the limits that used exactly its own bytes.
    private static void fuzz(Reader reader,int header,int sizeAt,String what,java.util.function.Predicate<Object> within) {
        int good=0;
        for (int i=0;i<100_000;i++) {
            var noise=noise(random.nextInt(i%100==0?40_000:header*3));
            // Half of the time the length is plausible, so that both ways are taken.
            if (i%2==0 && noise.length>=header) { noise[sizeAt]=0; noise[sizeAt+1]=(byte)random.nextInt(32); }
            var o=read(reader,noise,what+" of random bytes");
            if (o==null) continue;
            good++;
            check(within.test(o),what+" is over its limit");
        }
        check(good>1000 && good<99_000,"random bytes reach only one side of the "+what+" reader: "+good);
    }
    // A short packet that promises much must not make the reader reserve memory for it.
    private static void starve(Reader reader,java.util.function.Consumer<ByteBuf> header,String what) {
        var wire=bytes(header);
        for (int i=0;i<2000;i++) read(reader,wire,what);
        long before=memory.getCurrentThreadAllocatedBytes();
        for (int i=0;i<2000;i++) check(read(reader,wire,what)==null,"a "+what+" without its data was accepted");
        long each=(memory.getCurrentThreadAllocatedBytes()-before)/2000;
        check(each<8192,"refusing a "+what+" takes "+each+" bytes");
    }

    // ---------------------------------------------------------------- speakers

    private static void channels() {
        var corner=new BlockPos(100,64,-50);
        for (var facing:FACINGS) {
            var screen=new ScreenArea(corner,facing,16,9);
            var middle=screen.center();
            var right=ScreenArea.right(facing);
            // Blocks to the right of the middle of the screen, and from the screen towards the audience.
            interface Place { Vec3 at(double across,double depth); }
            Place place=(across,depth)->new Vec3(middle.x+right.getStepX()*across+facing.getStepX()*depth,65,middle.z+right.getStepZ()*across+facing.getStepZ()*depth);
            for (var kind:SpeakerBlock.Kind.values()) {
                boolean sub=kind==SpeakerBlock.Kind.SUB,center=kind==SpeakerBlock.Kind.CENTER,surround=kind==SpeakerBlock.Kind.SURROUND;
                String name=kind+" "+facing;
                check(Channel.suggest(kind,null,place.at(-9,1))==(sub?Channel.SUB:Channel.MONO),name+" without a screen");
                check(Channel.suggest(kind,screen,place.at(-9,1))==(sub?Channel.SUB:center?Channel.CENTER:Channel.LEFT),name+" left of the screen");
                check(Channel.suggest(kind,screen,place.at(9,1))==(sub?Channel.SUB:center?Channel.CENTER:Channel.RIGHT),name+" right of the screen");
                check(Channel.suggest(kind,screen,place.at(.5,1))==(sub?Channel.SUB:Channel.CENTER),name+" under the screen");
                check(Channel.suggest(kind,screen,place.at(-9,14))==(sub?Channel.SUB:center?Channel.CENTER:Channel.SIDE_LEFT),name+" behind the audience, left");
                check(Channel.suggest(kind,screen,place.at(9,14))==(sub?Channel.SUB:center?Channel.CENTER:Channel.SIDE_RIGHT),name+" behind the audience, right");
                // A surround speaker belongs to the sides much earlier than a tower.
                check(Channel.suggest(kind,screen,place.at(-9,4))==(sub?Channel.SUB:center?Channel.CENTER:surround?Channel.SIDE_LEFT:Channel.LEFT),name+" next to the front rows");
            }
        }
        var c=Channel.LEFT;
        for (int i=0;i<Channel.values().length;i++) {
            check(Channel.of(c.ordinal())==c,"channel number "+c);
            c=c.next();
        }
        check(c==Channel.LEFT && Channel.MONO.next()==Channel.LEFT,"the button goes through all channels");
    }

    // ---------------------------------------------------------------- limits

    private static void buckets() {
        long second=1_000_000_000L;
        for (long start:new long[]{0,-5*second,123_456_789_012L}) {
            var b=new TokenBucket(100,250,start);
            check(b.take(250,start) && !b.take(1,start),"burst");
            check(!b.take(100,start+second/2) && b.take(50,start+second/2) && !b.take(1,start+second/2),"half a second gives half of the rate");
            check(b.take(250,start+100*second) && !b.take(1,start+100*second),"a long pause gives one burst, not more");
            check(!b.take(251,start+1000*second),"nothing over the burst");
        }
        // Over a long time the rate holds, however the requests are spread.
        var b=new TokenBucket(120,240,0);
        int passed=0;
        long now=0;
        for (;now<60*second;now+=random.nextInt(2_000_000)) if (b.take(1,now)) passed++;
        check(passed<=120*60+240 && passed>=120*60+240-125,"requests in a minute: "+passed);
        // A clock that stands still or goes back gives nothing. A refused request costs nothing.
        b=new TokenBucket(100,100,10*second);
        check(b.take(100,10*second) && !b.take(1,9*second) && !b.take(1,-1000*second),"clock that goes back");
        b=new TokenBucket(100,100,10*second);
        check(b.take(100,10*second),"full bucket");
        for (int i=0;i<50;i++) { b.take(1000,9*second); b.take(1000,10*second); }
        // Jitter between threads: readings of one nanosecond clock may arrive in another order.
        check(!b.take(100,10*second),"a clock that swings by a second fills the bucket without any time passing");
        // Pacing: always spends and tells the time until the balance is even.
        b=new TokenBucket(1000,500,0);
        check(b.spend(500,0)==0 && b.spend(1000,0)==second && b.spend(500,0)==second*3/2 && b.spend(0,second*3/2)==0,"waiting time");
        long clock=0,sent=0;
        b=new TokenBucket(400_000,64*1024,0);
        for (int i=0;i<500;i++) { clock+=b.spend(24*1024,clock); sent+=24*1024; }
        double rate=(sent-64*1024)/(clock/1e9);
        check(Math.abs(rate/400_000-1)<.01,"paced at "+rate);
        // A lower limit holds at once.
        b=new TokenBucket(1000,1000,0);
        b.rate(10,20);
        check(!b.take(21,0) && b.take(20,0) && !b.take(11,second) && b.take(10,second),"changed rate");
    }

    private static CinemaConfig config(Path file,String text) throws Exception {
        Files.writeString(file,text,StandardCharsets.ISO_8859_1);
        var c=CinemaConfig.load(file);
        check(Files.readString(file,StandardCharsets.ISO_8859_1).equals(text),"the settings of the owner were overwritten");
        return c;
    }
    private static List<Object> values(CinemaConfig c) { return List.of(c.enabled,c.maxHeight,c.maxFps,c.maxKbps,c.videoRange,c.audioRange,c.maxShows); }

    private static void settings() throws Exception {
        var folder=Files.createTempDirectory("cinema-config");
        var file=folder.resolve("config/mine-os-cinema-server.properties");
        var defaults=values(new CinemaConfig());
        try {
            check(values(CinemaConfig.load(file)).equals(defaults) && Files.isRegularFile(file),"first start writes the defaults");
            check(values(CinemaConfig.load(file)).equals(defaults),"the written file reads back");
            check(Files.readString(file).contains("max-kbps=8000"),"readable file");
            check(values(config(file,"enabled = FALSE \nmax-height= 720 \nmax-fps=24\nmax-kbps=2500\nvideo-range=40\naudio-range=30\nmax-shows=2\n")).equals(List.of(false,720,24,2500,40,30,2)),"own values");
            check(values(config(file,"max-height=99999\nmax-fps=1000\nmax-kbps=2000000000\nvideo-range=5000\naudio-range=5000\nmax-shows=5000")).equals(List.of(true,2160,60,30000,160,128,64)),"upper limits");
            check(values(config(file,"max-height=-1\nmax-fps=0\nmax-kbps=0\nvideo-range=0\naudio-range=-7\nmax-shows=-1")).equals(List.of(true,360,5,300,8,8,0)),"lower limits");
            check(values(config(file,"max-height=1080p\nmax-fps=\nmax-kbps=99999999999999\nvideo-range=6e1\naudio-range=0x20\nmax-shows=eight\nunknown=1")).equals(defaults),"broken numbers");
            check(values(config(file,"")).equals(defaults) && values(config(file,"\u0000\u00ff\u0001=\n==\n#")).equals(defaults),"empty and binary files");
            // A bad escape stops the Java reader in the middle of the file.
            check(values(config(file,"max-shows=3\nnote=\\u12zz\nmax-fps=30")).get(6).equals(3),"file with a bad escape");
            Files.delete(file);
            Files.createDirectory(file);
            check(values(CinemaConfig.load(file)).equals(defaults),"a folder instead of the file");
        } finally {
            try (var files=Files.walk(folder)) { for (var f:files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(f); }
        }
    }

    private interface Group { void run() throws Exception; }
    private static void group(String name,Group group) {
        int before=failures.size();
        try { group.run(); }
        catch (Exception | Error e) { check(false,name+" threw "+e); e.printStackTrace(System.out); }
        System.out.println((failures.size()==before?"ok     ":"FAILED ")+name);
    }

    public static void main(String[] args) {
        // Expected complaints about broken files would hide the results.
        var quiet=java.util.logging.Logger.getLogger("MineOS Cinema");
        quiet.setLevel(java.util.logging.Level.OFF);
        group("screen joins",CinemaRulesTest::joining);
        group("screen limits",CinemaRulesTest::oversize);
        group("L-shapes, holes and random walls",CinemaRulesTest::shapes);
        group("screen geometry",CinemaRulesTest::geometry);
        group("saved state",CinemaRulesTest::state);
        group("damaged state",CinemaRulesTest::damage);
        group("rights",CinemaRulesTest::rights);
        group("control messages",CinemaRulesTest::messages);
        group("media messages",CinemaRulesTest::media);
        group("speaker roles",CinemaRulesTest::channels);
        group("rate limits",CinemaRulesTest::buckets);
        group("server settings",CinemaRulesTest::settings);
        java.lang.ref.Reference.reachabilityFence(quiet);
        if (!failures.isEmpty()) {
            System.out.println("Cinema rules: "+failures.size()+" failed checks");
            System.exit(1);
        }
        System.out.println("Cinema rules OK");
    }
}

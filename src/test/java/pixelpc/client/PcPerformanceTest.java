package pixelpc.client;

import java.nio.file.*;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.block.Blocks;
import pixelpc.*;

// Only loaded from the preview runner's separate test mod and fresh game directory.
public final class PcPerformanceTest implements ClientModInitializer {
    private static final int ARC_FANS=0b100_100_100_100_100_100;
    private Path out;

    private boolean started;
    public void onInitializeClient() {
        if (System.getProperty("pixelpc.testAssembly")==null) return;
        out=Path.of(System.getProperty("pixelpc.testAssembly"));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pixelpc","benchmark"),(g,t)->frame());
    }
    private void shot(Minecraft mc,String name) {
        Screenshot.takeScreenshot(mc.getMainRenderTarget(),img->{
            try(img) { img.writeToFile(out.resolve(name+".png")); }
            catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        });
    }
    private void tick(Minecraft mc) {
        if (!started && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
            started=true;
            String name="Bench-"+UUID.randomUUID();
            var settings=new LevelSettings(name,GameType.SURVIVAL,new LevelSettings.DifficultySettings(net.minecraft.world.Difficulty.PEACEFUL,false,true),false,WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(name,settings,new WorldOptions(42L,false,false),
                WorldPresets::createFlatWorldDimensions,mc.screen);
            return;
        }
        if (!started || mc.player==null || mc.level==null || mc.getSingleplayerServer()==null) return;
        if (Boolean.getBoolean("pixelpc.bios") && mc.player.onGround() && mc.getOverlay()==null) {
            bios(mc);
            return;
        }
        if (mc.screen!=null || !mc.player.onGround() || mc.getOverlay()!=null) return;
        if (Boolean.getBoolean("pixelpc.classic")) {
            classic(mc);
            return;
        }
        if (Boolean.getBoolean("pixelpc.monitors")) {
            monitors(mc);
            return;
        }
        if (Boolean.getBoolean("pixelpc.peripherals")) {
            peripherals(mc);
            return;
        }
        if (base==null) {
            base=mc.player.blockPosition();
            log("scene,run,frames,fps,low1");
            setup(mc);
        }
        if (!ready || reading) return;
        if (scene==NAMES.length) {
            if (!CLOSE && !visualChecks(mc)) return;
            try { Files.writeString(out.resolve("done.txt"),"PC benchmark finished"); }
            catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
            mc.stop();
            return;
        }
        if (warm++==60) {
            if (count()>0) {
                for(int i=0;i<count();i++) {
                    var pos=location(i);
                    if (!(mc.level.getBlockEntity(pos) instanceof DriveBay bay) || bay.visibleFans()!=ARC_FANS
                        || !mc.level.getBlockState(pos).getValue(BlockStateProperties.LIT))
                        throw new AssertionError("Incomplete tower "+pos);
                }
            }
            shot(mc,NAMES[scene]);
        }
        if (warm>180) {
            reading=true;
            begin=last=0;
        }
    }
    private void classic(Minecraft mc) {
        if (base==null) {
            base=mc.player.blockPosition().offset(0,1,2);
            var server=mc.getSingleplayerServer();
            var id=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();
                var player=server.getPlayerList().getPlayer(id);
                var tower=AssemblyScreen.item("tower_basic");
                var parts=new java.util.ArrayList<>(java.util.stream.Stream.of(
                    "board_pro","cpu_m3","ram_16","ram_16","gpu_16","fan_hush","fan_arc")
                    .map(AssemblyScreen::item).toList());
                while(parts.size()<10) parts.add(net.minecraft.world.item.ItemStack.EMPTY);
                parts.add(Fan.stack(1));
                tower.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(parts));
                var block=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc","tower_basic"));
                level.setBlockAndUpdate(base,block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
                block.setPlacedBy(level,base,level.getBlockState(base),player,tower);
                player.getInventory().setItem(0,AssemblyScreen.item("ssd_1024"));
                player.inventoryMenu.broadcastChanges();
            });
        }
        mc.player.setYRot(0);
        mc.player.setXRot(4);
        if (++check==40) use(mc,base);
        if (check==65) use(mc,base);
        if (check==100) {
            if (!(mc.level.getBlockEntity(base) instanceof DriveBay bay) ||
                bay.visibleFans()!=(2 | (4<<3) | (1<<15)) ||
                !mc.level.getBlockState(base).getValue(BlockStateProperties.LIT) ||
                !mc.level.getBlockState(base).toString().contains("drive=4"))
                throw new AssertionError("Classic mounts or SSD missing: "+mc.level.getBlockState(base));
            shot(mc,"classic");
        }
        if(check==120) {
            try { Files.writeString(out.resolve("done.txt"),"Classic Tower, two case fans, CPU fan and SSD passed"); }
            catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
            mc.stop();
        }
    }
    private void use(Minecraft mc,BlockPos pos) {
        mc.gameMode.useItemOn(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(
            net.minecraft.world.phys.Vec3.atCenterOf(pos),Direction.UP,pos,false));
    }
    private boolean warned;
    private float quietVolume,quietPitch;
    private static pixelpc.TowerCooling.Status sensors(DesktopScreen screen) {
        try {
            var field=DesktopScreen.class.getDeclaredField("bios");
            field.setAccessible(true);
            return ((TowerBios)field.get(screen)).status;
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    private void biosClick(DesktopScreen screen,int x,int y) {
        float scale=Math.min(screen.width/436f,screen.height/252f);
        screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(screen.width/2f+(x-212)*scale,
            screen.height/2f+(y-120)*scale,new net.minecraft.client.input.MouseButtonInfo(0,0)),false);
    }
    private final java.util.List<String> sounds=new java.util.concurrent.CopyOnWriteArrayList<>();
    private net.minecraft.client.resources.sounds.SoundInstance loop;
    private void bios(Minecraft mc) {
        if (base==null) {
            if (mc.screen!=null) return;
            mc.getSoundManager().addListener((sound,event,range)->{
                String id=sound.getIdentifier().toString();
                if (id.startsWith("pixelpc:") || id.contains("note_block")) {
                    System.out.println("Power check "+id);
                    if (id.equals("pixelpc:fan_loop")) loop=sound;
                    sounds.add(id);
                }
            });
            base=mc.player.blockPosition().offset(0,0,2);
            var server=mc.getSingleplayerServer();
            var id=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();
                var tower=base.east();
                place(level,tower,server.getPlayerList().getPlayer(id));
                level.setBlockAndUpdate(tower,level.getBlockState(tower).setValue(BlockStateProperties.LIT,false));
                var monitor=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc","monitor"));
                level.setBlockAndUpdate(base,monitor.defaultBlockState());
            });
            return;
        }
        var tower=base.east();
        if (++warm>2100) throw new AssertionError("BIOS timeout "+scene+" "+mc.screen);
        var screen=mc.screen instanceof DesktopScreen desktop?desktop:null;
        switch (scene) {
            case 0 -> { if (warm==35) {use(mc,tower);scene++;} }
            case 1 -> { if (warm==60) {use(mc,base);scene++;} }
            case 2 -> {
                if (screen==null) return;
                if (++check==10) shot(mc,"black");
                if (check==49) shot(mc,"post");
                if (check==55) screen.keyPressed(new net.minecraft.client.input.KeyEvent(261,0,0));
                if (check==70) biosClick(screen,198,220);
                if (check==75) {
                    biosClick(screen,185,40);
                    biosClick(screen,398,72);
                    biosClick(screen,185,137);
                    biosClick(screen,398,137);
                }
                if (check==106) {
                    int[] v=sensors(screen).tuning();
                    if (v[0]!=35 || v[4]!=75 || v[6]!=5 || v[7]!=5) throw new AssertionError(java.util.Arrays.toString(v));
                    shot(mc,"tuning");
                    biosClick(screen,50,188);
                }
                if (check==140) {
                    if (sensors(screen).tuning()[6]!=0) throw new AssertionError("Reset failed");
                    biosClick(screen,198,220);
                    shot(mc,"delete");
                    biosClick(screen,258,90);
                    biosClick(screen,258,148);
                    scene++;check=0;
                }
            }
            case 3 -> {
                if (++check==45) {
                    var manual=sensors(screen);
                    if (manual.cpuDuty()!=25 || manual.caseDuty()!=25) throw new AssertionError(manual);
                    shot(mc,"manual");
                    biosClick(screen,60,217);
                    scene++;check=0;
                }
            }
            case 4 -> {
                check++;
                if (!warned && screen!=null && sensors(screen).peak()>=85) {
                    warned=true;
                    quietVolume=loop.getVolume();
                    quietPitch=loop.getPitch();
                    System.out.println("Manual 25% volume="+quietVolume+" pitch="+quietPitch);
                    System.out.println("Warning "+sensors(screen));
                    shot(mc,"warning");
                }
                if (mc.level.getBlockState(tower).getValue(BlockStateProperties.LIT)) return;
                if (!warned) throw new AssertionError("Early shutdown");
                System.out.println("Thermal cutoff after "+check+" ticks");
                scene++;check=0;
            }
            case 5 -> {
                if (++check==20) use(mc,tower);
                if (check==65 && mc.level.getBlockState(tower).getValue(BlockStateProperties.LIT))
                    throw new AssertionError("Cooldown bypassed");
                if (check==320) use(mc,tower);
                if (check==350) {use(mc,base);scene++;check=0;}
            }
            case 6 -> {
                if(screen==null) return;
                if (++check==45) screen.keyPressed(new net.minecraft.client.input.KeyEvent(295,0,0));
                if (check==60) {
                    shot(mc,"restart");
                    biosClick(screen,219,90);
                    biosClick(screen,219,148);
                    biosClick(screen,60,217);
                    scene++;check=0;
                }
            }
            case 7 -> {
                if(screen==null) throw new AssertionError("Auto cooling failed");
                if (++check==400) {
                    if (loop==null || !loop.isLooping() || !mc.getSoundManager().isActive(loop)
                            || loop.getVolume()>.17f) throw new AssertionError("Fan loop not running quietly");
                    if (quietVolume<=0 || loop.getVolume()<=quietVolume+.03f || loop.getPitch()<=quietPitch+.1f)
                        throw new AssertionError("Fan audio did not follow RPM");
                    System.out.println("Auto volume="+loop.getVolume()+" pitch="+loop.getPitch());
                    var auto=sensors(screen);
                    if (auto.cpuSetting()!=0 || auto.caseSetting()!=0 || auto.peak()>=85 ||
                        auto.seconds()==0 || auto.cpuDuty()<=30) throw new AssertionError(auto);
                    System.out.println("Auto "+auto);
                    shot(mc,"automatic");
                    biosClick(screen,320,218);
                    scene++;check=0;
                }
            }
            case 8 -> {
                if (++check==95) shot(mc,"login");
                if(check==110) {
                    if (screen==null) throw new AssertionError("Missing login");
                    screen.onClose();
                    scene++;check=0;
                }
            }
            case 9 -> {
                if (++check==15) use(mc,tower);
                if (check==40 && mc.getSoundManager().isActive(loop)) throw new AssertionError("Fan still running after shutdown");
                if (check==50) use(mc,tower);
                if (check==78) use(mc,base);
                if (check==130) shot(mc,"unattended");
                if (check==255) shot(mc,"autoLogin");
                if (check==265) {
                    if(screen==null) throw new AssertionError("No unattended login");
                    var expected=java.util.List.of("pixelpc:power_on","pixelpc:post","pixelpc:fan_loop","pixelpc:power_off",
                        "pixelpc:power_on","pixelpc:post","pixelpc:fan_loop","pixelpc:power_off","pixelpc:power_on","pixelpc:post","pixelpc:fan_loop");
                    if (!sounds.equals(expected)) throw new AssertionError(sounds);
                    try { Files.writeString(out.resolve("done.txt"),"POST, Delete, F6, normal boot, thermal trip and power audio passed "+sounds); }
                    catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
                    mc.stop();
                }
            }
        }
    }

    private static final String[] DISPLAYS={"monitor_basic","monitor","monitor_pro"};
    private void monitors(Minecraft mc) {
        if (base==null) {
            base=mc.player.blockPosition().offset(0,1,3);
            mc.options.hideGui=true;
            mc.options.fov().set(39);
            mc.player.setYRot(0);
            mc.player.setXRot(4);
        }
        if (scene==3) {
            if (++warm<12) return;
            try { Files.writeString(out.resolve("done.txt"),"Monitor views captured"); }
            catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
            mc.stop();
            return;
        }
        if (++warm==1) {
            int mode=scene;
            var server=mc.getSingleplayerServer();
            server.execute(()->{
                var level=server.overworld();
                for (int i=0;i<3;i++) {
                    var pos=base.offset(i-1,0,0);
                    level.setBlockAndUpdate(pos.below(),Blocks.SMOOTH_STONE.defaultBlockState());
                    var block=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc",DISPLAYS[i]));
                    var def=block.getStateDefinition();
                    var state=block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH)
                        .setValue(BlockStateProperties.LIT,mode!=0)
                        .setValue((net.minecraft.world.level.block.state.properties.BooleanProperty)def.getProperty("webcam"),mode==2)
                        .setValue((net.minecraft.world.level.block.state.properties.IntegerProperty)def.getProperty("view"),mode==2?new int[]{1,6,7}[i]:0);
                    level.setBlock(pos,state,2);
                }
            });
        }
        if (warm==50) {
            for (int i=0;i<3;i++) {
                var state=mc.level.getBlockState(base.offset(i-1,0,0));
                if (state.getValue(BlockStateProperties.LIT)!=(scene!=0)) throw new AssertionError(state);
            }
            shot(mc,"monitors-"+scene++);
            warm=0;
        }
    }
    private static final String[] DEVICES={"mouse_basic","mouse","mouse_pro","microphone_basic","microphone","microphone_pro"};
    private void peripherals(Minecraft mc) {
        if (base==null) {
            base=mc.player.blockPosition().offset(0,1,1);
            mc.options.hideGui=true;
            mc.options.fov().set(35);
            mc.player.setYRot(0);
        }
        if (scene>=DEVICES.length*2) {
            if (++warm<10) return;
            try { Files.writeString(out.resolve("done.txt"),"Peripheral views captured"); }
            catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
            mc.stop();
            return;
        }
        String name=DEVICES[scene/2];
        boolean mic=name.startsWith("microphone"), angle=scene%2==1;
        var block=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc",name));
        // The HyperBlock thumb buttons are on the opposite side of the source model.
        var side=name.equals("mouse_pro")?Direction.WEST:Direction.EAST;
        var state=block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,angle?side:Direction.NORTH);
        var expected=mic?state.setValue((net.minecraft.world.level.block.state.properties.BooleanProperty)block.getStateDefinition().getProperty("diagonal"),angle):state;
        if (++warm==1) {
            mc.player.setXRot(mic?19:30);
            var server=mc.getSingleplayerServer();
            server.execute(()->{
                var level=server.overworld();
                level.setBlockAndUpdate(base.below(),Blocks.SMOOTH_STONE.defaultBlockState());
                level.setBlockAndUpdate(base,expected);
            });
        }
        if (warm==40) {
            if (mc.level.getBlockState(base)!=expected) throw new AssertionError("Unexpected device "+mc.level.getBlockState(base));
            shot(mc,name+(angle?"-side":"-front"));
            scene++;
            warm=0;
        }
    }

    private static final boolean CLOSE=Boolean.getBoolean("pixelpc.closeUp");
    private static final String[] NAMES=CLOSE?new String[]{"three-close"}:new String[]{"empty","one-near","one-far","ten-near","ten-far"};
    private BlockPos base;
    private int scene,run,warm,frames;
    private volatile boolean ready;
    private boolean reading;
    private long begin,last;
    private final long period=Integer.getInteger("pixelpc.seconds",60)*1_000_000_000L;
    private long[] times=new long[65536];
    private int count(){return CLOSE?3:scene==0?0:scene<3?1:10;}
    private BlockPos location(int i){
        // All three centres stay within the full-detail distance of 2.5 blocks.
        if (CLOSE) return base.offset(i-1,1,2);
        return base.offset(count()==1?0:i%5-2,i/5,scene%2==1?4:16);
    }
    private void setup(Minecraft mc) {
        ready=false;
        warm=run=0;
        var server=mc.getSingleplayerServer();
        var id=mc.player.getUUID();
        server.execute(()->{
            var player=server.getPlayerList().getPlayer(id);
            var level=player.level();
            level.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,server);
            level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                new net.minecraft.world.phys.AABB(base).inflate(128)).forEach(net.minecraft.world.entity.Entity::discard);
            player.setYRot(0);
            player.setXRot(4);
            for (int z:new int[]{4,16}) for(int x=-2;x<=2;x++) for(int y=0;y<2;y++)
                level.setBlockAndUpdate(base.offset(x,y,z),Blocks.AIR.defaultBlockState());
            // Removing the last scene ejects its components as expensive item entities.
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(base).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            for(int i=0;i<count();i++){
                var pos=location(i);
                place(level,pos,player);
            }
            ready=true;
        });
        mc.player.setYRot(0);
        mc.player.setXRot(4);
    }
    private void place(net.minecraft.server.level.ServerLevel level,BlockPos pos,net.minecraft.server.level.ServerPlayer player) {
        var tower=AssemblyScreen.item("tower_pro");
        tower.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(java.util.stream.Stream.of(
            "board_pro","cpu_m3","ram_16","ram_16","gpu_16","fan_arc","fan_arc","fan_arc","fan_arc","fan_arc","fan_arc")
            .map(AssemblyScreen::item).toList()));
        var block=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc","tower_pro"));
        level.setBlockAndUpdate(pos,block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
        block.setPlacedBy(level,pos,level.getBlockState(pos),player,tower);
        level.setBlockAndUpdate(pos,level.getBlockState(pos).setValue(BlockStateProperties.LIT,true));
    }
    // Follow the same physical tower through a power cycle and an atlas reload.
    private java.util.concurrent.CompletableFuture<Void> reload;
    private int check;
    private boolean visualChecks(Minecraft mc) {
        if (reload!=null) {
            if (!reload.isDone()) return false;
            reload.join();
            reload=null;
        }
        var pos=base.offset(0,1,4);
        switch (++check) {
            case 1 -> {
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->place(server.overworld(),pos,server.getPlayerList().getPlayer(id)));
            }
            case 40,44,85,89,130,180 -> {
                boolean powered=check<45 || check>=130;
                if (!(mc.level.getBlockEntity(pos) instanceof DriveBay bay) || bay.visibleFans()!=ARC_FANS
                    || mc.level.getBlockState(pos).getValue(BlockStateProperties.LIT)!=powered)
                    throw new AssertionError("Power cycle failed at "+check);
                shot(mc,"power-"+check);
            }
            case 45,90 -> {
                var server=mc.getSingleplayerServer();
                server.execute(()->{
                    var level=server.overworld();
                    level.setBlockAndUpdate(pos,level.getBlockState(pos).cycle(BlockStateProperties.LIT));
                });
            }
            case 131 -> reload=mc.reloadResourcePacks();
            case 181 -> {
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->place(server.overworld(),pos.north(2),server.getPlayerList().getPlayer(id)));
            }
            case 220,224,265 -> {
                if (!(mc.level.getBlockEntity(pos.north(2)) instanceof DriveBay bay) || bay.visibleFans()!=ARC_FANS)
                    throw new AssertionError("Missing close-up fans");
                shot(mc,"close-"+check);
            }
            case 225 -> {
                var server=mc.getSingleplayerServer();
                server.execute(()->{
                    var level=server.overworld();
                    level.setBlockAndUpdate(pos.north(2),level.getBlockState(pos.north(2))
                        .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
                });
            }
        }
        return check>275;
    }
    private void log(String line) {
        System.out.println(line);
        try { Files.writeString(out.resolve("fps.csv"),line+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND); }
        catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
    private void frame(){
        if(!reading)return;
        long now=System.nanoTime();
        if(begin==0){begin=last=now;return;}
        if(frames==times.length) times=java.util.Arrays.copyOf(times,frames*2);
        times[frames++]=now-last;
        last=now;
        if(now-begin<period)return;
        java.util.Arrays.sort(times,0,frames);
        int slow=Math.ceilDiv(frames,100);
        long sum=0;
        for(int i=frames-slow;i<frames;i++)sum+=times[i];
        log(String.format(java.util.Locale.ROOT,"%s,%d,%d,%.2f,%.2f",NAMES[scene],++run,frames,
            frames*1e9/(now-begin),slow*1e9/sum));
        frames=0;
        begin=0;
        if(run==3){
            reading=false;
            scene++;
            if(scene<NAMES.length)setup(Minecraft.getInstance());
        }
    }
}

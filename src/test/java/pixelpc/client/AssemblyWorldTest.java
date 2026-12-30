package pixelpc.client;

import java.nio.file.*;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import pixelpc.*;

// Only loaded from the preview runner's separate test mod and fresh game directory.
public final class AssemblyWorldTest implements ClientModInitializer {
    private Path out;
    private BlockPos bench,site;
    private int ticks,step,dustWait,cartonTick;
    private static final class Cartons extends net.minecraft.client.gui.screens.Screen {
        private final java.util.List<net.minecraft.world.item.ItemStack> boxes;
        Cartons() {
            super(net.minecraft.network.chat.Component.literal("TH-23"));
            boxes=BuiltInRegistries.ITEM.keySet().stream()
                .filter(k->k.getNamespace().equals("pixelpc") && k.getPath().startsWith("box_"))
                .map(k->k.getPath()).sorted().map(AssemblyScreen::item).toList();
            if (boxes.size()!=19) throw new AssertionError("Missing retail cartons");
        }
        @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g,int x,int y,float dt) {
            g.fill(0,0,width,height,0xff171d29);
            g.pose().pushMatrix();
            float scale=Math.min(width/460f,height/280f);
            g.pose().translate(width/2f,height/2f).scale(scale,scale).translate(-230,-140);
            for (int i=0;i<boxes.size();i++) {
                int left=60+18*i;
                g.fill(left,9,left+17,26,0xff999999);
                g.item(boxes.get(i),left,9);
                g.pose().pushMatrix();
                g.pose().translate(10+63*(i%7),34+81*(i/7)).scale(3.8f,3.8f);
                g.item(boxes.get(i),0,0);
                g.pose().popMatrix();
            }
            for (int i=0;i<2;i++) {
                var psu=AssemblyScreen.item(i==0?"psu_450":"psu_750");
                g.item(psu,407+18*i,9);
                g.pose().pushMatrix();
                g.pose().translate(325+63*i,196).scale(3.8f,3.8f);
                g.item(psu,0,0);
                g.pose().popMatrix();
            }
            g.pose().popMatrix();
        }
    }
    private BlockPos servicePos;
    private boolean started,applied;
    private int pasteStep;
    private static final boolean QUICK=Boolean.getBoolean("pixelpc.quick");
    private static final boolean DRY=Boolean.getBoolean("pixelpc.dry");
    private static final String[] KIT={"tower_pro","board_pro","cpu_m3","ram_16","ram_16","gpu_16","fan_frostik","fan_hush","fan_pearl","thermal_paste_syringe"};
    public void onInitializeClient() {
        if (System.getProperty("pixelpc.testAssembly")==null) return;
        out=Path.of(System.getProperty("pixelpc.testAssembly"));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    private static MouseButtonEvent mouse(AssemblyScreen s,int x,int y) {
        float scale=Math.min(s.width/500f,s.height/288f);
        return new MouseButtonEvent(s.width/2f+(x-246)*scale,s.height/2f+(y-140)*scale,new MouseButtonInfo(0,0));
    }
    // Move only the test client's virtual pointer, leaving the desktop cursor alone.
    private static void hover(Minecraft mc,AssemblyScreen s,int x,int y) {
        var pos=mouse(s,x,y);
        var handler=mc.mouseHandler;
        var window=mc.getWindow();
        try {
            var px=handler.getClass().getDeclaredField("xpos");
            var py=handler.getClass().getDeclaredField("ypos");
            px.setAccessible(true);
            py.setAccessible(true);
            px.setDouble(handler,pos.x()/handler.getScaledXPos(window,1));
            py.setDouble(handler,pos.y()/handler.getScaledYPos(window,1));
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
    private void shot(Minecraft mc,String name) {
        Screenshot.takeScreenshot(mc.getMainRenderTarget(),img->{
            try(img) { img.writeToFile(out.resolve(name+".png")); }
            catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        });
    }
    private int fitting,elapsed,deskStep,orderStep,lightStep,normalFov;
    private boolean cancelled;
    private void click(AssemblyScreen screen,int x,int y) {
        var e=mouse(screen,x,y);
        screen.mouseClicked(e,false);
        screen.mouseReleased(e);
    }
    private boolean remount,inspectSyringe;
    private int heldTicks,mountStep,wireStep;
    private void wire(AssemblyScreen s,int plug,int socket) {
        int x=319+Math.round((10-CableMesh.z(2,socket))*20);
        int y=127+Math.round((9-CableMesh.y(2,socket))*20);
        s.mouseClicked(mouse(s,55,67+plug*27),false);
        s.mouseDragged(mouse(s,x,y),x-55,y-67-plug*27);
        s.mouseReleased(mouse(s,x,y));
    }
    private static void expectFault(AssemblyScreen s,String code) {
        if (!s.diagnostic().equals(code)) throw new AssertionError("Expected "+code+" got "+s.diagnostic());
    }
    private void fit(Minecraft mc,AssemblyScreen screen) {
        ++elapsed;
        if (QUICK) {
            if (fitting==2 && !cancelled) {
                if (elapsed==11) click(screen,426,264);
                if (elapsed==20) {
                    if (screen.rig.size()!=1 || mc.player.getInventory().getItem(10).isEmpty())
                        throw new AssertionError("Quick cancellation consumed the board");
                    click(screen,420,264);
                    cancelled=true;
                    elapsed=0;
                }
                return;
            }
            if (fitting==4 && elapsed==2) {
                click(screen,270,14);
                click(screen,114,264);
                expectFault(screen,"M01");
                click(screen,270,14);
                expectFault(screen,"");
            }
            if (elapsed==11) shot(mc,"auto-"+fitting);
            if (elapsed<29) return;
            if (fitting>=8?screen.rig.fan(fitting-7).isEmpty():fitting==7?!screen.rig.canFinish():screen.rig.size()!=fitting)
                throw new AssertionError("Quick fitting "+fitting);
            fitting=elapsed=0;
            return;
        }
        if (elapsed<12) return;
        if (fitting==2 && !cancelled) {
            if (elapsed==12) {
                click(screen,264,60);
                click(screen,426,264);
            }
            if (elapsed==23) {
                if (screen.rig.size()!=1 || mc.player.getInventory().getItem(10).isEmpty())
                    throw new AssertionError("Cancellation consumed the board");
                click(screen,420,264);
                cancelled=true;
                elapsed=0;
            }
            return;
        }
        if (fitting==4) {
            if (elapsed==12) click(screen,114,264);
            if (elapsed==14) click(screen,319,65);
            if (elapsed==16) click(screen,319,190);
            if (elapsed==18) click(screen,319,127);
            if (elapsed==20) {
                click(screen,319,65);
                click(screen,319,190);
                expectFault(screen,"M01");
                shot(mc,"dimm-order");
            }
            if (elapsed==24) {
                if (screen.rig.size()!=3 || mc.player.getInventory().getItem(12).isEmpty())
                    throw new AssertionError("Trial consumed RAM");
                click(screen,40,264);
                expectFault(screen,"");
            }
            if (elapsed<28) return;
        }
        int start=fitting==4?28:12;
        int action=(elapsed-start)/4;
        if (elapsed%4==0 && (fitting==4 || fitting==5) && (action==3 || action==4)) expectFault(screen,"M02");
        if (elapsed%4==0 && fitting==7 && action==1) expectFault(screen,"C01");
        boolean screws=fitting==2 || fitting>=7;
        int count=screws?4:fitting==3?4:5;
        if (action>=count) {
            if (elapsed>=start+count*4+10) {
                if (fitting>=8) {
                    int slot=fitting-7;
                    if (screen.rig.fan(slot).isEmpty() || screen.rig.intake(slot)!=(slot==1))
                        throw new AssertionError("Direction at F"+(slot+1));
                } else if (fitting==7?!screen.rig.canFinish():screen.rig.size()!=fitting)
                    throw new AssertionError("Unfinished operation "+fitting+" size "+screen.rig.size());
                if (fitting==6 && !remount) {
                    if (!screen.rig.ready()) throw new AssertionError("GPU not seated");
                    click(screen,330,264);
                    remount=true;
                    step=6;
                }
                fitting=elapsed=0;
            }
            return;
        }
        if (elapsed%4!=0) return;
        if (fitting==7 && action==0) {
            click(screen,107,14);
            click(screen,270,78);
            click(screen,155,14);
        }
        if (fitting==8 && action==0) {
            click(screen,131,14);
            click(screen,256,64);
            click(screen,41,264);
        }
        shot(mc,"fit-"+fitting+"-"+action);
        if (fitting==6) {
            int x=action==2?319:213;
            int y=action==2?127:action==0 || action==3?108:146;
            for (int i=0;i<(action>=3?3:1);i++) click(screen,x,y);
        } else if (screws) {
            int x=319+(action%2==0?-1:1)*(fitting==2?55:fitting>=8?63:49);
            int y=127+(action<2?-1:1)*(fitting==2?67:fitting>=8?63:49);
            var point=mouse(screen,x,y);
            for (int i=0;i<(fitting==7?1:3);i++) {
                if (action%2==0) screen.mouseScrolled(point.x(),point.y(),0,1);
                else click(screen,x,y);
            }
        } else if (fitting==3) {
            if (action==0 || action==3) click(screen,382,action==0?89:162);
            else click(screen,319,127);
        } else {
            click(screen,319,switch(action){ case 0,4 -> 65; case 1,3 -> 190; default -> 127; });
        }
    }

    private void tick(Minecraft mc) {
        if (!started && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
            started=true;
            String name="Bench-"+UUID.randomUUID();
            var settings=new LevelSettings(name,GameType.SURVIVAL,LevelSettings.DifficultySettings.DEFAULT,false,WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(name,settings,new WorldOptions(42L,false,false),
                WorldPresets::createFlatWorldDimensions,mc.screen);
            return;
        }
        if (!started || mc.player==null || mc.level==null || mc.getSingleplayerServer()==null) return;
        if (bench==null) {
            if (cartonTick<10 && mc.player.onGround() && (mc.screen==null || mc.screen instanceof Cartons)) {
                if (cartonTick==0) mc.setScreen(new Cartons());
                if (++cartonTick==10) {
                    shot(mc,"cartons");
                    mc.setScreen(null);
                }
                return;
            }
            if (mc.screen!=null || !mc.player.onGround()) return;
            if (cartonTick>=10 && cartonTick<=100) {
                int frame=cartonTick++;
                String[] examples={"psu_450","psu_750","box_gpu_16","box_ram_32","box_cpu_m2","box_board_pro"};
                if ((frame-10)%15==0) {
                    var host=mc.getSingleplayerServer();
                    var id=mc.player.getUUID();
                    host.submit(()->host.getPlayerList().getPlayer(id).setItemInHand(InteractionHand.MAIN_HAND,
                        frame==100?net.minecraft.world.item.ItemStack.EMPTY:AssemblyScreen.item(examples[(frame-10)/15]))).join();
                }
                if (frame==24 || frame==39) shot(mc,frame==24?"orbit-450":"orbit-750");
                if (frame>40 && (frame-24)%15==0) shot(mc,examples[(frame-10)/15]);
                return;
            }
            bench=mc.player.blockPosition().relative(mc.player.getDirection(),2);
            var server=mc.getSingleplayerServer();
            var id=mc.player.getUUID();
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(id);
                var level=player.level();
                // A slime can kill a stationary survival player during the long cable checks.
                server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL,true);
                level.setBlockAndUpdate(bench,BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc","assembly_bench")).defaultBlockState());
                ServiceWorld.workshop(player,bench,!QUICK);
                if (!DRY) player.getInventory().setItem(19,AssemblyScreen.item("ssd_256"));
                for (int i=0;i<KIT.length-(DRY && !QUICK?1:0);i++) player.getInventory().setItem(9+i,AssemblyScreen.item(KIT[i]));
                player.inventoryMenu.broadcastChanges();
            });
            return;
        }
        if (step>=17) {
            mc.player.setYRot(0);
            mc.player.setXRot(4);
        }
        if (fitting!=0) {
            if (!(mc.screen instanceof AssemblyScreen screen)) throw new AssertionError("Lost workshop");
            fit(mc,screen);
            return;
        }
        if (++ticks>1600) throw new AssertionError("Assembly timed out at step "+step+" screen "+mc.screen);
        if (step==10 && ticks%9==4 && mc.screen instanceof AssemblyScreen s) {
            shot(mc,"mounts");
            s.mouseReleased(mouse(s,405,238));
            fitting=9;
        }
        if (step==8 && ticks%9==4 && mc.screen instanceof AssemblyScreen s) {
            shot(mc,"selection");
            s.mouseClicked(mouse(s,420,264),false);
            s.mouseReleased(mouse(s,420,264));
            fitting=7;
        }
        if (step==13 && ticks%9==4) shot(mc,"closing-panel");
        if (ticks%9!=0) return;
        if ((step==4 && !DRY && pasteStep==4 || step==12 && !QUICK && wireStep==12) && mc.screen==null) {
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(bench),Direction.UP,bench,false));
            return;
        }
        if (step==0) {
            if (!Assembly.bench(mc.level.getBlockState(bench))) return;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(bench),Direction.UP,bench,false));
        } else if (step<=13) {
            if (!(mc.screen instanceof AssemblyScreen s)) return;
            if (step==1 && QUICK && orderStep<12) {
                int order=orderStep++;
                if (order==0) click(s,162,42);
                if (order==1) { shot(mc,"orders"); click(s,247,DRY?125:85); }
                if (order==3) click(s,315,235);
                if (order==7) {
                    shot(mc,"client-post");
                    int id=0;
                    while (id<Cables.COUNT && !Cables.fault(id).equals(s.fault())) id++;
                    if (id==Cables.COUNT) throw new AssertionError("No ticket "+s.fault());
                    click(s,179+id%4*79,177+id/4*26);
                }
                if (order==9) {
                    shot(mc,"reward");
                    var host=mc.getSingleplayerServer();
                    host.submit(()->ServiceWorld.payout(host.getPlayerList().getPlayer(mc.player.getUUID()),DRY?3:1)).join();
                    click(s,420,261);
                }
                return;
            }
            if (step==1) {
                shot(mc,"empty");
                click(s,230,14);
                if (QUICK) click(s,282,14);
            }
            if (step==2) {
                shot(mc,"tool-tray");
                click(s,230,14);
            }
            if (step==3 && QUICK && !DRY && mountStep<22) {
                switch(mountStep++) {
                    case 0 -> click(s,284,236);
                    case 1 -> click(s,420,264);
                    case 5 -> {
                        if (!Rig.isSsd(s.rig.ssd())) throw new AssertionError("Automatic M.2");
                        mountStep=22;
                    }
                }
                return;
            }
            if (step==4 && DRY && QUICK && pasteStep<6) {
                switch(pasteStep++) {
                    case 0 -> click(s,205,14);
                    case 1 -> click(s,319,127);
                    case 2 -> click(s,320,264);
                    case 3 -> {
                        if (s.rig.pasteMask()!=ThermalPaste.CENTER) throw new AssertionError("Toolbar syringe");
                        click(s,181,14);
                    }
                    case 4 -> {
                        shot(mc,"brush");
                        click(s,319,127);
                    }
                    case 5 -> {
                        if (s.rig.pasteMask()!=0 || ThermalPaste.remaining(s.inventory(18))!=15)
                            throw new AssertionError("Brush refund or missed dot");
                        System.out.println("TH-20 brush removed one dot without refund");
                    }
                }
                return;
            }
            if (step==3 && !DRY && mountStep<22) {
                int n=mountStep++;
                switch(n) {
                    case 0,14 -> {
                        if (!s.rig.ssd().isEmpty()) throw new AssertionError("SSD not removed");
                        click(s,284,236);
                    }
                    case 5 -> { if (!Rig.isSsd(s.inventory(19))) throw new AssertionError("Cancelled SSD consumed"); }
                    case 1,6,15 -> click(s,420,264);
                    case 3,8,17 -> {
                        shot(mc,"m2-insert");
                        click(s,249,143);
                    }
                    case 4 -> click(s,425,264);
                    case 9,18 -> {
                        shot(mc,"m2-press");
                        click(s,378,89);
                    }
                    case 10,19 -> {
                        shot(mc,"m2-screw");
                        for (int i=0;i<3;i++) click(s,389,143);
                    }
                    case 12,21 -> {
                        if (!Rig.isSsd(s.rig.ssd())) throw new AssertionError("SSD missing at "+n);
                        if (n==12) click(s,284,236);
                    }
                }
                return;
            }
            if (step==4 && !DRY && !applied) {
                switch (pasteStep++) {
                    case 0 -> {
                        if (!s.rig.needsPaste()) throw new AssertionError("CPU should accept paste");
                        shot(mc,"cpu");
                        var cpu=mouse(s,280,96);
                        s.mouseClicked(new MouseButtonEvent(cpu.x(),cpu.y(),new MouseButtonInfo(1,0)),false);
                    }
                    case 1 -> {
                        click(s,319,127);
                        click(s,319,127);
                        click(s,283,91);
                        click(s,355,163);
                    }
                    case 2 -> {
                        shot(mc,"two-drops");
                        click(s,320,264);
                    }
                    case 3 -> {
                        if (s.rig.pasteMask()!=257 || ThermalPaste.remaining(s.inventory(18))!=14)
                            throw new AssertionError("Two doses not saved");
                        s.onClose();
                    }
                    case 4 -> {
                        if (s.rig.pasteMask()!=257) throw new AssertionError("Reopened bench lost paste");
                        if (QUICK) click(s,282,14);
                        var cpu=mouse(s,280,96);
                        s.mouseClicked(new MouseButtonEvent(cpu.x(),cpu.y(),new MouseButtonInfo(1,0)),false);
                    }
                    case 5 -> {
                        click(s,283,91);
                        click(s,355,91);
                        click(s,283,163);
                    }
                    case 6 -> {
                        shot(mc,"four-drops");
                        click(s,320,264);
                        applied=true;
                    }
                }
                return;
            }
            if (step==4) {
                shot(mc,DRY?"dry":"paste");
                if (!DRY && (s.rig.pasteMask()!=ThermalPaste.CORNERS || s.rig.coverage()!=100 || ThermalPaste.remaining(s.inventory(18))!=12)) throw new AssertionError("Paste top-up");
                if (s.rig.needsPaste()!=DRY || !s.rig.canMountCooler()) throw new AssertionError("Paste missed CPU");
            }
            if (step==6 && remount) {
                int cards=0;
                for (int i=0;i<36;i++) if (s.rig.graphics(s.inventory(i))) cards+=s.inventory(i).getCount();
                if (s.rig.ready() || s.rig.size()!=5 || cards!=1) throw new AssertionError("GPU undo: "+cards);
                System.out.println("TH-15 GPU returned once, reinstalling");
            }
            if (step<=9) {
                int[][] targets={{319,121},{295,112},{280,96},{303,96},{309,96},{292,134},{420,264},{375,238},{405,238}};
                var p=targets[step-1];
                if (step==7) {
                    if (DRY && QUICK) {
                        var pos=mouse(s,53,162);
                        s.mouseScrolled(pos.x(),pos.y(),0,-1);
                    }
                    s.mouseClicked(mouse(s,53,162),false);
                    s.mouseReleased(mouse(s,53,162));
                } else s.mouseClicked(mouse(s,53,DRY && QUICK && step>=4 && step<=6?126:89),false);
                s.mouseDragged(mouse(s,p[0],p[1]),-100,35);
                if (step!=9) s.mouseReleased(mouse(s,p[0],p[1]));
                if (step>=2 && step<=6 || step==8) fitting=step;
            } else if (step==10) {
                shot(mc,"assembled");
                if (s.rig.dryCooler()!=DRY || !s.rig.canFinish() || s.rig.memory()!=32 || s.rig.fanMask()!=(136 | 5<<15)) throw new AssertionError("Build "+s.rig.stage()+" mask "+s.rig.fanMask());
                s.mouseClicked(mouse(s,334,115),false);
                s.mouseDragged(mouse(s,319,70),-30,-75);
                s.mouseReleased(mouse(s,319,70));
                s.mouseScrolled(s.width*2/3,s.height/2,0,1);
            } else if (step==11) {
                int d=deskStep++;
                if (d==0) { shot(mc,"rotated"); click(s,360,44); }
                if (d==1) click(s,320,232);
                if (d==5) {
                    if (!s.fault().equals("P01")) throw new AssertionError("Monitor "+s.fault());
                    shot(mc,"post-unwired");
                    click(s,66,208);
                }
                if (!QUICK && d>=7 && d<=10) for (int turn=0;turn<3;turn++) click(s,319+(d%2==1?-89:89),127+(d<9?-52:52));
                if (d==7) shot(mc,"psu");
                if (d<12) return;
                if (s.rig.watts()!=750) throw new AssertionError("PSU not installed "+s.rig.watts());
            } else if (step==12 && QUICK) {
                int n=wireStep++;
                if (n==0) click(s,416,259);
                if (n==2) shot(mc,"auto-wire");
                if (n<6) return;
                if (n==6) {
                    if (!s.rig.wired() || Cables.obstruction(s.rig.cables())!=0) throw new AssertionError("Automatic wiring");
                    click(s,363,107);
                }
                if (n==7) {
                    if (s.rig.wired()) throw new AssertionError("Could not reroute");
                    click(s,43,264);
                    click(s,44,40);
                }
                if (n==10) {
                    if (!s.rig.wired() || Cables.has(s.rig.cables(),Cables.REAR)) throw new AssertionError("Front automatic wiring");
                    click(s,363,107);
                }
                if (n==11) { click(s,132,264); click(s,44,40); }
                if (n<14) return;
                if (!s.rig.wired() || Cables.obstruction(s.rig.cables())!=0) throw new AssertionError("Rear automatic wiring");
                System.out.println("TH-18 TH-19 automatic front and rear rerouting passed");
                click(s,409,265);
                click(s,416,259);
            } else if (step==12) {
                int n=wireStep++;
                switch(n) {
                    case 0 -> {
                        if (s.rig.wired()) throw new AssertionError("New PC prewired");
                        click(s,416,259);
                    }
                    case 1 -> wire(s,0,1);
                    case 2 -> {
                        if (s.rig.cables()!=0) throw new AssertionError("Wrong plug accepted");
                        shot(mc,"wrong-port");
                    }
                    case 3,4,5,6,7,8,9 -> {
                        expectFault(s,new String[]{"P01","P02","P03","P04","F01","F02","P05"}[n-3]);
                        if (n==7) shot(mc,"cpu-fan-fault");
                        int i=n-3;
                        if (i%2==0) {
                            click(s,55,67+27*i);
                            click(s,319+Math.round((10-CableMesh.z(2,i))*20),127+Math.round((9-CableMesh.y(2,i))*20));
                        } else wire(s,i,i);
                        if (n==9) hover(mc,s,55,121);
                    }
                    case 10 -> {
                        if (!s.rig.wired() || Cables.obstruction(s.rig.cables())!=45) throw new AssertionError("Loose cables "+s.rig.cables());
                        expectFault(s,"");
                        shot(mc,"loose");
                        hover(mc,s,0,0);
                        click(s,249,59);
                    }
                    case 11 -> {
                        if (s.rig.wired()) throw new AssertionError("Unplug");
                        expectFault(s,"P02");
                        s.onClose();
                    }
                    case 12 -> {
                        if (s.rig.cables()!=125) throw new AssertionError("Partial wiring lost "+s.rig.cables());
                        click(s,280,43);
                    }
                    case 13 -> {
                        click(s,55,67);
                        click(s,134,263);
                    }
                    case 14 -> {
                        shot(mc,"guided");
                        click(s,363,107);
                    }
                    case 15,16,17 -> wire(s,n-14,n-14);
                    case 18,19,20 -> {
                        click(s,120,67+(n-14)*27);
                        if (n==20) hover(mc,s,55,121);
                    }
                    case 21 -> {
                        if (!s.rig.wired() || Cables.obstruction(s.rig.cables())!=0) throw new AssertionError("Ties");
                        expectFault(s,"");
                        shot(mc,"managed");
                        hover(mc,s,0,0);
                        click(s,409,265);
                    }
                    case 22 -> shot(mc,"wired-tower");
                    case 23 -> click(s,360,44);
                    case 24 -> click(s,320,232);
                    case 28 -> {
                        if (!s.fault().isEmpty()) throw new AssertionError("POST "+s.fault());
                        shot(mc,"post-ok");
                    }
                    case 29 -> click(s,420,261);
                    case 30 -> click(s,416,259);
                }
                if (n<30) return;
            } else {
                if (!s.rig.empty()) throw new AssertionError("Bench still occupied");
                s.onClose();
            }
        } else if (step==14) {
            int count=0;
            for (int i=0;i<36;i++) {
                var stack=mc.player.getInventory().getItem(i);
                if ((!DRY || QUICK) && Rig.syringe(stack)) {
                    if (ThermalPaste.remaining(stack)!=(DRY?15:12)) throw new AssertionError("Dose count after assembly");
                    continue;
                }
                if (!stack.isEmpty()) {
                    var rig=new Rig();
                    if (!stack.has(DataComponents.CONTAINER) || !rig.insert(stack).isEmpty() || rig.dryCooler()!=DRY || rig.fanMask()!=(136 | 5<<15))
                        throw new AssertionError("Inventory mismatch "+stack);
                    count+=stack.getCount();
                }
            }
            if (count!=1) throw new AssertionError("Expected exactly one PC");
            shot(mc,"bench");
            site=bench.relative(mc.player.getDirection().getClockWise());
            var server=mc.getSingleplayerServer();
            var id=mc.player.getUUID();
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(id);
                var inv=player.getInventory();
                for (int i=1;i<36;i++) if (inv.getItem(i).has(DataComponents.CONTAINER))
                    inv.setItem(0,inv.removeItemNoUpdate(i));
                if (!DRY) {
                    var tower=inv.removeItemNoUpdate(0);
                    inv.setItem(0,inv.removeItemNoUpdate(18));
                    inv.setItem(18,tower);
                }
                player.inventoryMenu.broadcastChanges();
            });
        } else if (step==15) {
            if (!DRY && !inspectSyringe) {
                if (!Rig.syringe(mc.player.getMainHandItem()) || ++heldTicks<2) return;
                inspectSyringe=true;
                shot(mc,"syringe");
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    var inv=player.getInventory();
                    var syringe=inv.removeItemNoUpdate(0);
                    inv.setItem(0,inv.removeItemNoUpdate(18));
                    inv.setItem(18,syringe);
                    player.inventoryMenu.broadcastChanges();
                });
                return;
            }
            if (!mc.player.getMainHandItem().has(DataComponents.CONTAINER)) return;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(
                Vec3.atCenterOf(site.below()).add(0,.5,0),Direction.UP,site.below(),false));
        } else if (step==16) {
            if (!(mc.level.getBlockEntity(site) instanceof DriveBay bay) || bay.visibleFans()!=(136 | 5<<15)
                    || bay.visuals()!=(bay.visibleFans() | 3<<18 | 2<<20 | 2<<22 | (QUICK?0:2<<Rig.FLOW_SHIFT) | 2<<Rig.SUPPLY_SHIFT))
                throw new AssertionError("Placed PC mismatch "+mc.level.getBlockState(site));
            var host=mc.getSingleplayerServer();
            host.submit(()->ServiceWorld.lights(host.getPlayerList().getPlayer(mc.player.getUUID()),site)).join();
            if (!DRY) {
                var server=mc.getSingleplayerServer();
                server.submit(()->ServiceWorld.checkSsd(server.getPlayerList().getPlayer(mc.player.getUUID()),site)).join();
            }
            if (bay.cables()!=(QUICK?127 | 127<<7:127 | 15<<7 | 112<<14)) throw new AssertionError("Placed routes "+bay.cables());
            if (QUICK) System.out.println("TH-25 quick cancel, assembly, automatic wiring and single PC placement passed");
            else {
                System.out.println("TH-18 TH-19 incorrect port, unplug, partial reopen, rear routes, ties and placement passed");
                System.out.println("TH-17 F2 intake and F3 exhaust retained on placement");
                System.out.println("TH-20 board 12 manual turns, cooler 4 electric clicks");
            }
            shot(mc,"placed");
        } else if (step<=29) {
            var server=mc.getSingleplayerServer();
            var id=mc.player.getUUID();
            if (step==17) {
                if (!(mc.level.getBlockEntity(site) instanceof DriveBay installed) || installed.rgb()!=46)
                    throw new AssertionError("Client RGB sync");
                var lit=mc.player.blockPosition().offset(0,1,2);
                if (lightStep==0) server.submit(()->ServiceWorld.demo(server.getPlayerList().getPlayer(id),site,lit)).join();
                if (lightStep==4) shot(mc,"rgb-front");
                if (lightStep==5) server.submit(()->ServiceWorld.switchOff(server.getPlayerList().getPlayer(id),lit)).join();
                if (lightStep==8) shot(mc,"rgb-off");
                if (lightStep==9) {
                    normalFov=mc.options.fov().get();
                    mc.options.fov().set(35);
                }
                if (lightStep>=9 && lightStep<25) {
                    int view=(lightStep-9)/4;
                    boolean rear=view>=2,back=view%2==1;
                    if ((lightStep-9)%4==0) server.submit(()->ServiceWorld.cableView(
                        server.getPlayerList().getPlayer(id),lit,rear,back)).join();
                    if ((lightStep-9)%4==3) {
                        var tower=(DriveBay)mc.level.getBlockEntity(lit);
                        if (tower.cables()!=(rear?127|127<<7:127)) throw new AssertionError("Cable route sync");
                        shot(mc,(rear?"rear":"front")+(back?"-wall":"-window"));
                    }
                }
                if (lightStep==25) mc.options.fov().set(normalFov);
                if (lightStep==25) server.submit(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    ServiceWorld.demo(player,site,lit.west());
                    ServiceWorld.demo(player,site,lit.east());
                }).join();
                if (lightStep==29) shot(mc,"angled");
                if (lightStep++<30) return;
            }
            if (servicePos==null) servicePos=mc.player.blockPosition().offset(0,1,2);
            var center=servicePos;
            if (step>17) {
                int previous=(step-18)%4;
                int stage=previous<2?3:0;
                if (!(mc.level.getBlockEntity(center) instanceof DriveBay bay) || bay.dustStage()!=stage) {
                    if (++dustWait<=5) return;
                    throw new AssertionError("Dust sync at step "+step+" state "+mc.level.getBlockState(center));
                }
                dustWait=0;
                shot(mc,"panel-"+((step-18)/4)+"-"+previous);
            }
            if (step<29) {
                int index=(step-17)/4,action=(step-17)%4;
                var tower=AssemblyScreen.item(new String[]{"tower_basic","tower","tower_pro"}[index]);
                var parts=new java.util.ArrayList<>(java.util.stream.Stream.of("board_pro","cpu_m3","ram_16","ram_16","gpu_16","fan_hush","fan_arc")
                    .map(AssemblyScreen::item).toList());
                while (parts.size()<10) parts.add(net.minecraft.world.item.ItemStack.EMPTY);
                parts.add(Fan.stack(1));
                tower.set(DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(parts));
                server.submit(()->ServiceWorld.run(server.getPlayerList().getPlayer(id),center,tower,action)).join();
            }
        } else {
            try { Files.writeString(out.resolve("done.txt"),"Survival fitting, tools, wiring, one PC, placement, all panels and brush cleaning passed"); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            mc.stop();
        }
        System.out.println("Assembly test step "+step);
        step++;
    }
}

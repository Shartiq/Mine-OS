package pixelpc;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

// Customer parts never enter player inventory. The server owns the test fixture.
public final class ServiceOrders {
    private record Ticket(DriveBay bench,Rig fixture,int socket,boolean repair,long started) {}
    private static final Map<ServerPlayer,Ticket> tickets=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> next=new WeakHashMap<>();
    private static ItemStack item(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("pixelpc",name)));
    }
    static Rig fixture(int socket) {
        var rig=new Rig();
        for (String id:new String[]{"tower_pro","board_plus","cpu_m1","ram_8","gpu_4"}) rig.insert(item(id));
        rig.swapFan(Fan.CPU,item("fan_hush"));
        rig.swapFan(0,item("fan_arc"));
        rig.startWiring();
        for (int i=0;i<Cables.COUNT;i++) if (i!=socket) rig.connect(i,i,Cables.REAR_ROUTE);
        return rig;
    }
    public static boolean eligible(Rig rig) {
        return rig.post(true).isEmpty() && rig.memory()>=16 && !rig.dryCooler() && rig.ssd().isEmpty();
    }
    static String act(ServerPlayer user,DriveBay bay,int action) {
        long now=user.level().getGameTime();
        if (now<next.getOrDefault(user,0L)) return "rest";
        int pay;
        if (action==2) {
            if (!eligible(bay.rig) || bay.rig.finish().isEmpty()) return "spec";
            pay=24;
        } else if (action==0 || action==1) {
            int socket=user.getRandom().nextInt(Cables.COUNT);
            var fixture=fixture(socket);
            tickets.put(user,new Ticket(bay,fixture,socket,action==1,now));
            return (action==1?"repair":"check")+fixture.post(false);
        } else {
            var ticket=tickets.get(user);
            if (ticket==null || ticket.bench!=bay || now-ticket.started>2400) return "expired";
            if (now-ticket.started<20) return "wait";
            tickets.remove(user);
            next.put(user,now+100);
            if (action!=10+ticket.socket) return "wrong";
            if (ticket.repair) {
                if (!ticket.fixture.connect(ticket.socket,ticket.socket,Cables.REAR_ROUTE)
                        || !ticket.fixture.post(true).isEmpty()) return "wrong";
            }
            pay=ticket.repair?3:1;
        }
        next.put(user,now+600);
        var reward=new ItemStack(Items.EMERALD,pay);
        if (!user.addItem(reward)) user.drop(reward,false);
        return "paid"+pay;
    }
}

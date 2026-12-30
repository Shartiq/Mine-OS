package pixelpc;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

final class AtmSession {
    final UUID token=UUID.randomUUID();
    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos pos;
    private UUID account;
    private boolean pending;
    private long sequence,nextSale;

    AtmSession(ServerPlayer player,BlockPos pos) {
        this.player=player;
        level=player.level();
        this.pos=pos.immutable();
    }
    boolean active() {
        return player.level()==level && player.isAlive() && !player.isRemoved() && !player.isSpectator()
            && player.isWithinBlockInteractionRange(pos,1.0) && level.getBlockState(pos).getBlock() instanceof AtmBlock;
    }
    private void reply(String action,String value) {
        ServerPlayNetworking.send(player,new Control(action,token.toString(),value));
    }
    void open() { reply("atmOpen",Long.toString(pos.asLong())); }

    void login(MineIdRequest request,MineIdStore store,BooleanSupplier current) {
        if (!active() || pending || account!=null) return;
        boolean register=request.action().equals("register");
        if (!register && !request.action().equals("login")) return;
        pending=true;
        var server=level.getServer();
        store.submit(player.getUUID(),register,request.name(),request.pin()).whenComplete((result,error)->
            server.execute(()->{
                if (!current.getAsBoolean() || !active()) return;
                if (error!=null || result.account()==null) {
                    pending=false;
                    reply("atmAuth",error==null?result.status():"storage");
                    return;
                }
                store.library(result.account(),false).whenComplete((wallet,failure)->server.execute(()->{
                    if (!current.getAsBoolean() || !active()) return;
                    pending=false;
                    if (failure!=null) { reply("atmAuth","storage"); return; }
                    account=result.account();
                    reply("atmAuth","ok "+result.name()+" "+wallet.balance());
                }));
            }));
    }

    void sell(Control packet,MineIdStore store,boolean purchases) {
        if (account==null || !active() || !token.toString().equals(packet.target()) || packet.value().length()>96) return;
        String[] args=packet.value().split(" ",-1);
        var sale=AtmSale.parse(args,sequence);
        if (!args[0].equals(Long.toString(sequence))) return;
        sequence++;
        if (sale==null) { result("changed",0,0); return; }
        if (player.gameMode()!=GameType.SURVIVAL) { result("survival",0,0); return; }
        if (level.getGameTime()<nextSale) { result("wait",0,0); return; }
        nextSale=level.getGameTime()+5;
        int slot=sale.slot(),count=sale.count();
        var inventory=player.getInventory();
        if (sale.buying()) {
            if (!purchases) result("disabled",0,0);
            else buy(sale,store);
            return;
        }
        var stack=inventory.getItem(slot);
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        String item=id.getPath();
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty() || stack.getCount()<count
                || !id.getNamespace().equals("minecraft") || !item.equals(sale.item())) {
            result("changed",0,0); return;
        }
        // No other game tick may change this slot before commit or rollback.
        var original=stack.copy();
        long balance;
        try {
            balance=sale.settle(store,account,()->inventory.removeItem(slot,count).getCount(),
                ()->inventory.setItem(slot,original));
        } catch (java.io.IOException | RuntimeException failure) {
            System.getLogger("MineBank").log(System.Logger.Level.WARNING,"ATM exchange failed",failure);
            result("storage",0,0);
            return;
        } finally {
            inventory.setChanged();
        }
        if (balance<0) result("limit",0,0);
        else result("sold",sale.amount(),balance);
    }
    private void buy(AtmSale sale,MineIdStore store) {
        var inventory=player.getInventory();
        var item=Workshop.packed(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(sale.item())));
        var unit=new net.minecraft.world.item.ItemStack(item);
        if (unit.isEmpty() || sale.count()>unit.getMaxStackSize()) { result("changed",0,0); return; }
        var before=new java.util.LinkedHashMap<Integer,net.minecraft.world.item.ItemStack>();
        var after=new java.util.LinkedHashMap<Integer,net.minecraft.world.item.ItemStack>();
        int remaining=sale.count();
        // Merge matching plain stacks first, then use empty slots. Never drop overflow.
        for (int pass=0;pass<2 && remaining>0;pass++) {
            for (int i=0;i<36 && remaining>0;i++) {
                var stack=inventory.getItem(i);
                if (pass==0 ? stack.isEmpty() || stack.getItem()!=item || !stack.getComponentsPatch().isEmpty()
                            : !stack.isEmpty()) continue;
                int add=Math.min(remaining,unit.getMaxStackSize()-stack.getCount());
                if (add<=0) continue;
                before.put(i,stack.copy());
                after.put(i,unit.copyWithCount(stack.getCount()+add));
                remaining-=add;
            }
        }
        if (remaining!=0) { result("full",0,0); return; }
        long balance;
        try {
            balance=sale.settle(store,account,()->{
                after.forEach(inventory::setItem);
                return sale.count();
            },()->before.forEach(inventory::setItem));
        } catch (java.io.IOException | RuntimeException failure) {
            System.getLogger("MineBank").log(System.Logger.Level.WARNING,"ATM purchase failed",failure);
            result("storage",0,0);
            return;
        } finally { inventory.setChanged(); }
        if (balance<0) result("funds",0,0);
        else result("bought",sale.amount(),balance);
    }
    private void result(String status,long amount,long balance) {
        reply("atmSale",status+" "+sequence+" "+amount+" "+balance);
    }
}

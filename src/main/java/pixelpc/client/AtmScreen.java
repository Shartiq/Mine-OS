package pixelpc.client;

import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import pixelpc.AtmBlock;
import pixelpc.AtmPrices;
import pixelpc.Control;

final class AtmScreen extends Screen {
    private static final int NAVY=0xff102936, GREEN=0xff087360, MINT=0xff83f4c5, WHITE=0xffffffff,
        PAPER=0xffeaf3ef, INK=0xff143340, MUTED=0xff45606a, RED=0xff9e3635;
    private final BlockPos pos;
    private final LoginPanel login;
    private final List<Row> prices=new ArrayList<>(),shop=new ArrayList<>(),hardware=new ArrayList<>();
    private record Row(int slot,String id,ItemStack stack) {
        int count() { return slot==-2?stack.getMaxStackSize():stack.getCount(); }
        long price() { return slot==-2?AtmPrices.quote(id,1).subtotal():AtmPrices.ITEMS.get(id); }
        long amount(int n) { return slot==-2?AtmPrices.cost(id,n):AtmPrices.total(id,n); }
    }
    private Row selected;
    private String account="",status="";
    private long balance,sequence,paid;
    private int offset,quantity=1,waiting;
    private boolean store,buying,catalog,confirm,timeout;

    AtmScreen(UUID token,BlockPos pos) {
        super(Component.literal("MineBank"));
        this.pos=pos;
        login=new LoginPanel(minecraft.font,token,true);
        for (String id:AtmPrices.ITEMS.keySet()) prices.add(new Row(-1,id,new ItemStack(
            BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id)))));
        for (String id:AtmPrices.HARDWARE.keySet()) hardware.add(new Row(-2,id,new ItemStack(
            BuiltInRegistries.ITEM.getValue(Identifier.parse(id)))));
        for (var row:prices) if (AtmPrices.SHOP.containsKey(row.id)) shop.add(new Row(-2,row.id,row.stack));
    }
    private List<Row> rows() {
        if (store) return hardware;
        if (buying) return shop;
        if (catalog) return prices;
        var items=new ArrayList<Row>();
        var inventory=minecraft.player.getInventory();
        for (int i=0;i<36;i++) {
            var stack=inventory.getItem(i);
            if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) continue;
            var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (id.getNamespace().equals("minecraft") && AtmPrices.ITEMS.containsKey(id.getPath()))
                items.add(new Row(i,id.getPath(),stack.copy()));
        }
        return items;
    }
    void receive(Control packet) {
        if (!login.token.toString().equals(packet.target())) return;
        String[] parts=packet.value().split(" ");
        try {
            if (packet.action().equals("atmAuth") && account.isEmpty()) {
                if (parts.length!=3 || !parts[0].equals("ok")) { login.fail(parts[0]); return; }
                balance=Long.parseLong(parts[2]);
                account=parts[1];
            } else if (packet.action().equals("atmSale") && parts.length==4 && Long.parseLong(parts[1])==sequence+1) {
                sequence++;
                waiting=0;
                timeout=confirm=false;
                selected=null;
                status=parts[0];
                if (status.equals("sold") || status.equals("bought")) {
                    paid=Long.parseLong(parts[2]);
                    balance=Long.parseLong(parts[3]);
                }
            }
        } catch (NumberFormatException invalid) { onClose(); }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (minecraft.player==null || minecraft.level==null || !minecraft.player.isAlive()
                || !minecraft.player.isWithinBlockInteractionRange(pos,1.0)
                || !(minecraft.level.getBlockState(pos).getBlock() instanceof AtmBlock)) { onClose(); return; }
        if (account.isEmpty()) login.tick();
        if (waiting>0 && --waiting==0) { timeout=true; status="timeout"; }
    }
    @Override public void removed() {
        if (minecraft.getConnection()!=null) login.send("close");
        login.dispose();
        super.removed();
    }
    private float scale() { return Math.min(width/436f,height/252f); }
    private boolean survival() { return minecraft.gameMode!=null && minecraft.gameMode.getPlayerMode()==GameType.SURVIVAL; }
    private static String tr(String key) { return Component.translatable("gui.pixelpc.atm."+key).getString(); }
    private static String money(long n) { return String.format(Locale.ROOT,"%d.%02d Ɛ",n/100,n%100); }
    private void text(GuiGraphicsExtractor g,String s,int x,int y,int w,int color) {
        g.text(font,font.plainSubstrByWidth(s,w),x,y,color,false);
    }
    private void right(GuiGraphicsExtractor g,String s,int r,int y,int color) {
        g.text(font,s,r-font.width(s),y,color,false);
    }
    private int mx,my;
    private boolean hit(int x,int y,int w,int h) { return mx>=x && mx<x+w && my>=y && my<y+h; }
    private void button(GuiGraphicsExtractor g,String s,int x,int y,int w,int h,boolean enabled) {
        int color=!enabled?MUTED:hit(x,y,w,h)?0xff159782:GREEN;
        g.fill(x,y,x+w,y+h,color);
        text(g,s,x+Math.max(3,(w-font.width(s))/2),y+h/2-4,w-6,WHITE);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float dt) {
        g.fill(0,0,width,height,0x90000000);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float dt) {
        float s=scale();
        mx=(int)((x-width/2f)/s+212); my=(int)((y-height/2f)/s+120);
        g.pose().pushMatrix();
        g.pose().translate((width-424*s)/2,(height-240*s)/2).scale(s,s);
        g.fill(-3,-3,427,243,NAVY);
        g.fill(0,0,424,2,MINT);
        if (account.isEmpty()) login.render(g,mx,my);
        else draw(g);
        g.pose().popMatrix();
    }
    private static String feeLabel() {
        return tr("fee")+" "+AtmPrices.WITHDRAWAL_PERCENT+"%";
    }
    private void line(GuiGraphicsExtractor g,String label,String value,int y,int color) {
        text(g,label,255,y,146-font.width(value),color);
        right(g,value,405,y,color);
    }
    private void draw(GuiGraphicsExtractor g) {
        text(g,"MineBank  /  ATM",12,12,123,MINT);
        text(g,"@"+account,138,12,125,WHITE);
        right(g,money(balance),383,12,MINT);
        button(g,"×",393,6,24,20,true);
        g.fill(0,32,424,240,PAPER);
        button(g,tr("sell"),10,40,54,21,!catalog && !buying);
        button(g,tr("prices"),66,40,51,21,catalog);
        button(g,tr("withdraw"),119,40,60,21,buying && !store);
        button(g,"Mine-OS",181,40,57,21,store);
        var list=rows();
        offset=Math.min(offset,Math.max(0,list.size()-6));
        if (list.isEmpty()) text(g,tr("empty"),16,88,222,MUTED);
        for (int i=0;i<6 && offset+i<list.size();i++) {
            var row=list.get(offset+i);
            int y=66+i*23;
            boolean active=selected!=null && selected.slot==row.slot && selected.id.equals(row.id);
            g.fill(10,y,238,y+22,active?MINT:hit(10,y,228,22)?0xffd2e7df:WHITE);
            g.item(row.stack,14,y+3);
            String title=row.stack.getHoverName().getString();
            if (store && font.width(title)>136) {
                String first=font.plainSubstrByWidth(title,136);
                int space=first.lastIndexOf(' ');
                if (space>0) first=first.substring(0,space);
                text(g,first,35,y+2,136,INK);
                text(g,title.substring(first.length()).stripLeading(),35,y+12,136,MUTED);
            } else text(g,title,35,y+7,catalog || buying?136:107,INK);
            if (!catalog && !buying) right(g,"×"+row.count(),163,y+7,MUTED);
            right(g,money(row.price()),233,y+7,GREEN);
        }
        button(g,"▲",10,209,33,22,offset>0);
        button(g,"▼",205,209,33,22,offset+6<list.size());
        text(g,(list.isEmpty()?0:offset+1)+" – "+Math.min(offset+6,list.size())+" / "+list.size(),72,216,125,MUTED);
        g.fill(246,40,414,204,WHITE);
        if (selected==null) {
            text(g,tr(store?"storePick":buying?"pick":catalog?"unit":"choose"),255,54,152,INK);
            text(g,tr(buying?"fromBank":catalog?"browse":"plain"),255,75,152,MUTED);
            if (buying) text(g,store?tr("fixed"):feeLabel(),255,91,150,MUTED);
            if (status.equals("sold") || status.equals("bought")) {
                text(g,(buying?"-":"+")+money(paid),255,114,150,GREEN);
                text(g,tr("balance"),255,143,150,MUTED);
                text(g,money(balance),255,157,150,INK);
            }
        } else {
            g.item(selected.stack,255,48);
            text(g,selected.stack.getHoverName().getString(),276,52,134,INK);
            text(g,money(selected.price())+" × "+quantity,255,76,150,MUTED);
            if (!confirm) {
                button(g,"−",255,92,30,22,quantity>1);
                button(g,"+",289,92,30,22,quantity<selected.count());
                button(g,"½",323,92,32,22,true);
                button(g,tr("all"),359,92,46,22,true);
            } else text(g,tr(store?"storeConfirm":buying?"confirmBuy":"confirm"),255,99,150,RED);
            if (buying) {
                var quote=AtmPrices.quote(selected.id,quantity);
                if (store) text(g,tr("fixed"),255,127,150,MUTED);
                else {
                    line(g,tr("subtotal"),money(quote.subtotal()),119,INK);
                    line(g,feeLabel(),"+"+money(quote.fee()),133,MUTED);
                }
                g.fill(255,145,405,146,PAPER);
                line(g,tr("pay"),"-"+money(quote.total()),151,quote.total()>balance?RED:GREEN);
            } else {
                text(g,tr("receive"),255,124,150,MUTED);
                text(g,"+"+money(selected.amount(quantity)),255,139,150,GREEN);
            }
            boolean enabled=survival() && waiting==0 && !timeout;
            if (confirm) button(g,tr("cancel"),255,168,69,26,enabled);
            button(g,tr(buying?(confirm?(store?"buy":"withdraw"):"reviewBuy"):(confirm?"sell":"review")),confirm?328:255,168,confirm?77:150,26,enabled);
        }
        String key=!survival()?"survival":status;
        if (!key.isEmpty()) text(g,tr(key),248,216,172,(key.equals("sold") || key.equals("bought"))?GREEN:RED);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean twice) {
        if (event.button()!=0) return true;
        mx=(int)((event.x()-width/2.0)/scale()+212); my=(int)((event.y()-height/2.0)/scale()+120);
        if (account.isEmpty()) { login.click(mx,my); return true; }
        if (hit(393,6,24,20)) { onClose(); return true; }
        if (waiting>0 || timeout) return true;
        if (hit(10,40,228,21)) {
            store=mx>=181; buying=mx>=119; catalog=mx>=66 && !buying; selected=null; confirm=false; offset=0; status="";
        } else if (hit(10,209,33,22)) page(-6);
        else if (hit(205,209,33,22)) page(6);
        else if (!catalog && hit(10,66,228,138)) {
            var items=rows();
            int i=offset+(my-66)/23;
            if (i<items.size()) { selected=items.get(i); quantity=1; confirm=false; status=""; }
        } else if (selected!=null && survival()) {
            if (!confirm) {
                if (hit(255,92,30,22)) quantity=Math.max(1,quantity-1);
                if (hit(289,92,30,22)) quantity=Math.min(selected.count(),quantity+1);
                if (hit(323,92,32,22)) quantity=Math.max(1,selected.count()/2);
                if (hit(359,92,46,22)) quantity=selected.count();
                if (hit(255,168,150,26)) confirm=true;
            } else if (hit(255,168,69,26)) confirm=false;
            else if (!twice && hit(328,168,77,26)) {
                waiting=200;
                status="waiting";
                ClientPlayNetworking.send(new Control("atmSell",login.token.toString(),
                    sequence+" "+(buying?"buy":selected.slot)+" "+selected.id+" "+quantity+" "+selected.amount(quantity)));
            }
        }
        return true;
    }
    private void page(int step) { offset=Math.clamp(offset+step,0,Math.max(0,rows().size()-6)); }
    @Override public boolean mouseScrolled(double x,double y,double h,double v) {
        if (!account.isEmpty()) page(-(int)Math.signum(v));
        return true;
    }
    @Override public boolean keyPressed(KeyEvent e) {
        if (e.key()==256) {
            if (account.isEmpty() && login.closeNotice()) return true;
            if (confirm && waiting==0 && !timeout) confirm=false;
            else onClose();
        } else if (account.isEmpty()) login.key(e);
        return true;
    }
    @Override public boolean charTyped(CharacterEvent e) {
        if (account.isEmpty()) login.type(e.codepointAsString());
        return true;
    }
}

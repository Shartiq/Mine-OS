package pixelpc.client.apps.steamine;

import java.util.ArrayList;
import java.util.List;
import pixelpc.steamine.Items;
import pixelpc.steamine.Wire;

// Community market: players sell paid profile items to each other for MineCoin.
// The server moves items and coins; a listed item leaves the seller's inventory.
final class Market {
    record Listing(String id,String seller,String display,Items.Item item,long price,long time) {}

    private final App app;
    List<Listing> listings=List.of();
    boolean loaded;
    // Selling: chosen item and the price being typed in whole MineCoins.
    Items.Item selling;
    String price="";
    boolean typing;
    String message="";

    Market(App app) { this.app=app; }

    boolean open() { return app.showingMarket(); }

    void reload() { app.send("market",Wire.msg()); }

    void handle(String op,Wire.Msg m) {
        if (op.equals("sold")) {
            Items.Item item=Items.item(m.get("item"));
            message="soldTo";
            if (item!=null) {
                app.chat.sale=new String[]{item.key(),m.get("buyer"),Long.toString(m.big("price",0))};
                app.chat.toastTicks=120;
            }
            return;
        }
        var out=new ArrayList<Listing>();
        for (var row:m.rows()) {
            Items.Item item=Items.item(Wire.get(row,"item"));
            if (item==null) continue;
            out.add(new Listing(Wire.get(row,"id"),Wire.get(row,"seller"),Wire.get(row,"display"),item,
                Wire.big(row,"price",0),Wire.big(row,"time",0)));
        }
        listings=List.copyOf(out);
        loaded=true;
    }

    // Owned paid items that can be put up for sale.
    List<Items.Item> sellable() {
        var out=new ArrayList<Items.Item>();
        if (app.profile==null) return out;
        for (Items.Item item:Items.SHOP) if (app.profile.owns(item)) out.add(item);
        return out;
    }

    void choose(Items.Item item) {
        selling=item;
        price="";
        typing=true;
        message="";
    }

    void list() {
        if (selling==null) return;
        long coins;
        try { coins=Long.parseLong(price); } catch (NumberFormatException e) { message="badPrice"; return; }
        if (coins<1 || coins>1_000_000) { message="badPrice"; return; }
        app.send("sell",Wire.msg().put("item",selling.id()).put("price",coins*100));
        selling=null;
        price="";
        typing=false;
        message="listed";
    }

    void buy(Listing l) {
        message="";
        app.send("marketBuy",Wire.msg().put("id",l.id()));
    }

    void cancel(Listing l) {
        message="";
        app.send("cancel",Wire.msg().put("id",l.id()));
    }

    boolean type(String input) {
        if (!typing || selling==null) return false;
        for (char c:input.toCharArray()) if (c>='0' && c<='9' && price.length()<7) price+=c;
        return true;
    }

    boolean key(int key) {
        if (!typing || selling==null) return false;
        switch (key) {
            case 259 -> { if (!price.isEmpty()) price=price.substring(0,price.length()-1); }
            case 256 -> { typing=false; selling=null; }
            case 257, 335 -> list();
            default -> { return false; }
        }
        return true;
    }
}

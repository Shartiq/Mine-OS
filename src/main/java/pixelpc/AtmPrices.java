package pixelpc;

import java.util.*;

// Vanilla item paths only. One hundred units equal 1 MC.
public final class AtmPrices {
    private AtmPrices() {}
    public static final Map<String,Integer> ITEMS;
    static {
        var prices=new LinkedHashMap<String,Integer>();
        for (String entry:List.of("coal:15","copper:8","iron:50","gold:100","redstone:10",
                "lapis:15","diamond:800","emerald:200")) {
            var parts=entry.split(":");
            String ore=parts[0];
            int price=Integer.parseInt(parts[1]);
            String mined=switch(ore) {
                case "iron","copper","gold" -> "raw_"+ore;
                case "lapis" -> "lapis_lazuli";
                default -> ore;
            };
            prices.put(mined,price);
            if (mined.startsWith("raw_")) prices.put(ore+"_ingot",price+price/5);
            int yield=switch(ore) { case "copper","redstone" -> 4; case "lapis" -> 6; default -> 1; };
            prices.put(ore+"_ore",price*yield);
            prices.put("deepslate_"+ore+"_ore",price*yield);
        }
        prices.put("quartz",25);
        prices.put("nether_quartz_ore",25);
        prices.put("nether_gold_ore",45);
        prices.put("ancient_debris",2500);
        prices.put("netherite_scrap",2600);
        prices.put("netherite_ingot",11000);
        for (String wood:List.of("oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak",
                "crimson","warped")) {
            String log=wood+(wood.equals("crimson") || wood.equals("warped")?"_stem":"_log");
            prices.put(log,10);
            prices.put("stripped_"+log,10);
        }
        prices.put("amethyst_shard",25);
        prices.put("ender_pearl",125);
        prices.put("blaze_rod",150);
        prices.put("prismarine_crystals",60);
        prices.put("honeycomb",30);
        prices.put("ghast_tear",500);
        prices.put("echo_shard",1800);
        prices.put("heart_of_the_sea",3500);
        prices.put("nether_star",10000);
        ITEMS=Collections.unmodifiableMap(prices);
    }

    public static long total(String item,int quantity) {
        Integer price=ITEMS.get(item);
        if (price==null || quantity<1 || quantity>64) throw new IllegalArgumentException("Invalid sale");
        return (long)price*quantity;
    }
}

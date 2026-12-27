package pixelpc;

import java.util.*;

// Vanilla resources use plain paths. Hardware uses explicit pixelpc IDs. One hundred units equal 1 Ɛ.
public final class AtmPrices {
    private AtmPrices() {}
    public static final int WITHDRAWAL_PERCENT=3;
    public static final Map<String,Integer> ITEMS;
    public static final Map<String,Integer> SHOP;
    public static final Map<String,Integer> HARDWARE;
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
        var shop=new LinkedHashMap<String,Integer>();
        prices.forEach((item,price)->{
            // Ore drops and smelting yields can be worth more than the raw material.
            if (!item.endsWith("_ore") && !item.startsWith("raw_") && !item.equals("ancient_debris"))
                shop.put(item,price);
        });
        SHOP=Collections.unmodifiableMap(shop);
        var equipment=new LinkedHashMap<String,Integer>();
        // Fixed prices in whole Emers, grouped in display order.
        for (String entry:List.of("computer:125","minebook_go:625","minebook_one:1375","minebook_pro:2750",
                "desk:20","chair:40","monitor_basic:45","monitor:210","monitor_pro:95",
                "keyboard_basic:10","keyboard:20","keyboard_pro:70","mouse_basic:5","mouse:60","mouse_pro:20","desk_mat:10",
                "tower_basic:30","tower:50","tower_pro:160","psu_450:65","psu_750:130",
                "thermal_paste_syringe:5","fan_frostik:8","fan_hush:18","fan_noctis:24","fan_arc:45","fan_pearl:55",
                "board_mini:60","board_plus:110","board_pro:175","cpu_m1:75","cpu_m2:225","cpu_m3:550",
                "ram_8:30","ram_16:75","ram_32:175","gpu_4:90","gpu_8:275","gpu_16:700",
                "hdd_500:55","hdd_3072:210","ssd_256:110","ssd_1024:300",
                "webcam:40","microphone_basic:20","microphone:50","microphone_pro:140","speaker:35","console:175","arcpad:30","disc:15","television:225","tv_remote:15")) {
            String[] pair=entry.split(":");
            equipment.put("pixelpc:"+pair[0],100*Integer.parseInt(pair[1]));
        }
        HARDWARE=Collections.unmodifiableMap(equipment);
    }

    public record Quote(long subtotal,long fee) {
        public long total() { return subtotal+fee; }
    }

    public static long cost(String item,int count) { return quote(item,count).total(); }

    public static Quote quote(String item,int count) {
        Integer fixed=HARDWARE.get(item);
        if (fixed!=null) {
            if (count<1 || count>64) throw new IllegalArgumentException("Invalid store quantity");
            return new Quote((long)fixed*count,0);
        }
        Integer price=SHOP.get(item);
        if (price==null || count<1 || count>(item.equals("ender_pearl")?16:64))
            throw new IllegalArgumentException("Invalid ATM purchase");
        long subtotal=(long)price*count;
        // Round once per withdrawal, never once per unit.
        return new Quote(subtotal,Math.ceilDiv(subtotal*WITHDRAWAL_PERCENT,100L));
    }

    public static long total(String item,int quantity) {
        Integer price=ITEMS.get(item);
        if (price==null || quantity<1 || quantity>64) throw new IllegalArgumentException("Invalid sale");
        return (long)price*quantity;
    }
}

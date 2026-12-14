package pixelpc.client.apps.steamine;

// Store catalog. Steamine sells games and apps; only games list system requirements.
// Prices are in MineCoin cents (MC). Requirements are placeholders until real PC parts exist.
final class Catalog {
    private Catalog() {}

    enum Kind { GAME, APP }

    // label keys: the row name, the minimum and the recommended value.
    record Requirement(String name,String min,String rec) {}

    record Entry(String id,Kind kind,long price,String genre,String developer,String publisher,
                 String release,String[] tags,String[] features,Requirement[] requirements) {}

    static final Entry MINE=new Entry("mine",Kind.GAME,pixelpc.GameLibrary.MINE_PRICE,"genre","Mine-OS","Steamine",
        "13.12.2026",
        new String[]{"tagClicker","tagSingle","tagCasual","tagFree"},
        new String[]{"featSingle","featMedals","featSaves","featOffline"},
        new Requirement[]{
            new Requirement("reqOs","reqOsMin","reqOsRec"),
            new Requirement("reqCpu","reqCpuMin","reqCpuRec"),
            new Requirement("reqRam","reqRamMin","reqRamRec"),
            new Requirement("reqGpu","reqGpuMin","reqGpuRec"),
            new Requirement("reqDisk","reqDiskMin","reqDiskRec")});

    static final Entry[] ALL={MINE};

    static String price(long cents) { return cents==0?Ui.label("freePrice"):Ui.money(cents); }
}

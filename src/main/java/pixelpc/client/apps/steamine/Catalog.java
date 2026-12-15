package pixelpc.client.apps.steamine;

import java.util.Locale;
import pixelpc.steamine.Games;

// Store catalog. Steamine sells games and apps; both can list system requirements.
// Prices come from pixelpc.steamine.Games, which the server charges.
final class Catalog {
    private Catalog() {}

    enum Kind { GAME, APP }

    // label keys: the row name, the minimum and the recommended value.
    record Requirement(String name,String min,String rec) {}

    // title: translation key of the name. search: lower-case names in every language.
    // about: label keys for the description lines; the first one is the short summary.
    record Entry(String id,String title,String[] search,Kind kind,String genre,String developer,String publisher,
                 String release,String[] about,String[] tags,String[] features,Requirement[] requirements) {
        long price() { return Games.get(id).price(); }
        String name() { return net.minecraft.network.chat.Component.translatable(title).getString(); }
        boolean matches(String query) {
            String q=query.strip().toLowerCase(Locale.ROOT);
            for (String s:search) if (s.contains(q)) return true;
            return false;
        }
        boolean medals() { return id.equals(Games.MINE); }
    }

    private static Requirement[] requirements(String ramMin,String ramRec,String diskMin,String diskRec) {
        return new Requirement[]{
            new Requirement("reqOs","reqOsMin","reqOsRec"),
            new Requirement("reqCpu","reqCpuMin","reqCpuRec"),
            new Requirement("reqRam",ramMin,ramRec),
            new Requirement("reqGpu","reqGpuMin","reqGpuRec"),
            new Requirement("reqDisk",diskMin,diskRec)};
    }

    static final Entry MINE=new Entry(Games.MINE,"gui.pixelpc.mine.title",new String[]{"шахта","deep dig"},
        Kind.GAME,"genre","Mine-OS","Steamine","13.12.2026",
        new String[]{"description","rules","bonus","offlineHint","shafts"},
        new String[]{"tagClicker","tagSingle","tagCasual","tagFree"},
        new String[]{"featSingle","featMedals","featSaves","featOffline"},
        requirements("reqRamMin","reqRamRec","reqDiskMin","reqDiskRec"));

    static final Entry SNAKE=new Entry(Games.SNAKE,"gui.pixelpc.snake.title",new String[]{"рудный змей","ore snake","рудний змій"},
        Kind.GAME,"genreArcade","Mine-OS","Steamine","15.12.2026",
        new String[]{"snakeAbout","snakeRules","snakeOres","snakeSpeed","snakeRecord"},
        new String[]{"tagArcade","tagSingle","tagRetro"},
        new String[]{"featSingle","featRecord","featKeyboard"},
        requirements("reqRamSmallMin","reqRamSmallRec","reqDiskSmallMin","reqDiskSmallRec"));

    static final Entry BLASTER=new Entry(Games.BLASTER,"gui.pixelpc.blaster.title",new String[]{"подрывник","blaster","підривник"},
        Kind.GAME,"genrePuzzle","Mine-OS","Steamine","15.12.2026",
        new String[]{"blasterAbout","blasterRules","blasterFlags","blasterFirst","blasterRecord"},
        new String[]{"tagPuzzle","tagSingle","tagLogic"},
        new String[]{"featSingle","featRecord","featMouse"},
        requirements("reqRamSmallMin","reqRamSmallRec","reqDiskSmallMin","reqDiskSmallRec"));

    static final Entry STUDIO=new Entry(Games.STUDIO,"gui.pixelpc.steamine.studioTitle",
        new String[]{"minestudio","mine studio","музыка","музика","студия","студія","music","piano roll"},
        Kind.APP,"musicGenre","MineSoft","MineSoft","15.12.2026",
        new String[]{"studioAbout","studioBeats","studioPiano","studioMix","studioSave"},
        new String[]{"musicGenre","studioBeats","studioPiano"},
        new String[]{"featKeyboard","featMouse","featSaves","featOffline"},
        requirements("reqRamSmallMin","reqRamRec","reqDiskSmallMin","reqDiskRec"));

    static final Entry[] ALL={MINE,SNAKE,BLASTER,STUDIO};

    static Entry get(String id) {
        for (Entry e:ALL) if (e.id().equals(id)) return e;
        return null;
    }

    static String price(long cents) { return cents==0?Ui.label("freePrice"):Ui.money(cents); }
}

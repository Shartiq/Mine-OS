package pixelpc.client.apps.steamine;

import pixelpc.steamine.Items;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;

// The signed-in account as last reported by the server ("me" replies). Read-only on the
// client: every change is a request, and the server answers with a fresh state.
final class Account {
    private Profile.Card card;
    private long spent, wallet, last;
    private boolean favorite, installed;
    private java.util.Set<String> stars=java.util.Set.of(), installedGames=java.util.Set.of();

    Account(Wire.Msg me) { update(me); }

    void update(Wire.Msg me) {
        card=Wire.card(me);
        spent=me.big("spent",0);
        wallet=me.big("wallet",0);
        last=me.big("last",0);
        favorite=me.flag("star");
        installed=me.flag("installed");
        stars=split(me.get("stars"));
        installedGames=split(me.get("installedGames"));
    }

    String name() { return card.name(); }
    Profile.Card card() { return card; }
    long wallet() { return wallet; }
    long lastLaunch() { return last; }
    long play() { return card.play(); }
    boolean owns() { return card.owns(); }
    boolean favorite() { return favorite; }
    boolean installed() { return installed; }
    boolean owns(Items.Item item) { return card.has(item); }
    boolean owns(String game) { return card.owns(game); }
    boolean favorite(String game) { return stars.contains(game); }
    boolean installed(String game) { return installedGames.contains(game); }

    private static java.util.Set<String> split(String list) {
        var out=new java.util.LinkedHashSet<String>();
        for (String id:list.split(",")) if (!id.isBlank()) out.add(id);
        return java.util.Set.copyOf(out);
    }
    int points(int medals) { return Profile.points(card.play(),spent,medals); }
}

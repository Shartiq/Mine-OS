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

    Account(Wire.Msg me) { update(me); }

    void update(Wire.Msg me) {
        card=Wire.card(me);
        spent=me.big("spent",0);
        wallet=me.big("wallet",0);
        last=me.big("last",0);
        favorite=me.flag("star");
        installed=me.flag("installed");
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
    int points(int medals) { return Profile.points(card.play(),spent,medals); }
}

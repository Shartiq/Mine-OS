package pixelpc;

import java.nio.file.Files;
import java.util.*;
import static pixelpc.PokerHistory.Metric.*;

public final class PokerHistoryTest {
    static PokerHistory totals(String page) {
        return PokerHistory.decode(page.lines().findFirst().orElseThrow().split(" ")[3]);
    }
    public static void main(String[] args) throws Exception {
        var id=UUID.randomUUID();
        var props=new Properties();
        var rng=new Random(20);
        for (int h=1;h<=56;h++) {
            var game=new Holdem(rng);
            assert game.act(0) && game.act(1000) && game.act(-1) && game.act(-1) && game.act(-1);
            assert game.done && game.pot==35 && game.award[0]==35;
            PokerHistory.record(props,id,game,0,0,h,"You,Nova,Atlas,Jade");
        }
        var first=PokerHistory.page(props,id,"h 0 0");
        assert first.lines().count()==5 && first.lines().skip(1).findFirst().orElseThrow().startsWith("56|");
        var last=PokerHistory.page(props,id,"h 0 12");
        assert last.lines().count()==3 && last.lines().skip(2).findFirst().orElseThrow().startsWith("7|");
        var stats=totals(first);
        assert stats.get(HANDS)==56 && stats.get(WINS)==56 && stats.get(BEST_STREAK)==56;
        assert stats.get(PFR)==56 && stats.get(VPIP)==56 && stats.get(ALL_INS)==56;
        assert stats.get(BEST_PROFIT)==25 && stats.get(WAGERED)==560 && stats.get(PAID)==1960;
        assert totals(PokerHistory.page(props,id,"h 1 0")).get(HANDS)==0;
        assert totals(PokerHistory.page(props,UUID.randomUUID(),"h 0 0")).get(HANDS)==0;
        assert PokerHistory.page(props,id,"h 0 -1").equals("h error");
        pixelpc.client.apps.dime.LobbyTest.archive(first,last);
        var game=new Holdem(rng);
        for (int h=0;h<1000;h++) {
            while (!game.done) {
                if (game.actor<0) game.advance();
                else if (game.minRaise(game.actor)>0 && rng.nextInt(4)==0) game.act(game.minRaise(game.actor));
                else game.act(rng.nextInt(8)==0?-1:0);
            }
            int[] sums=new int[4];
            for (var a:game.actions) sums[a.seat()]+=a.kind()==8?-a.amount():a.amount();
            assert Arrays.equals(sums,game.paid);
            for (int seat=0;seat<4;seat++) if (game.seated[seat]) {
                String[] v=game.snapshot(seat).split(" ");
                for (int k=0;k<4;k++) {
                    int real=(seat+k)%4;
                    boolean reveal=k==0 || game.showdown && !game.folded[real];
                    assert Integer.parseInt(v[22+9*k])==(reveal?game.hole[real][0]:-1);
                    assert Integer.parseInt(v[23+9*k])==(reveal?game.hole[real][1]:-1);
                }
            }
            game.start();
        }
        var dir=Files.createTempDirectory("poker-history");
        var bank=new MineBank(dir);
        var tables=new Holdem.Tables();
        String state=tables.play(id,"p sync",bank);
        while (state.split(" ")[6].equals("0")) {
            var v=state.split(" ");
            state=tables.play(id,"p "+v[1]+(v[4].equals("0")?" 0":" step1"),bank);
        }
        tables.play(id,"p sync",bank);
        tables.play(id,"p "+state.split(" ")[1]+" deal",bank);
        assert totals(new MineBank(dir).pokerHistory(id,"h 0 0")).get(HANDS)==1;
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("DC-20: 1000 action ledgers, visibility, 50-hand retention, navigation, isolation and restart passed");
    }
}

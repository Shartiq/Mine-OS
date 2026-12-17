package pixelpc;

import java.nio.file.Files;
import java.util.*;

public final class PokerRoomsTest {
    static String[] call(PokerRooms rooms,UUID id,String action,long time) throws Exception {
        return rooms.play(id,"User"+Math.abs(id.hashCode()%999), "m "+action,time).split(" ");
    }
    static void fund(MineBank bank,UUID id) throws Exception {
        bank.execute(id,new MineBank.User(id,"User"),"daily 0",n->null,1000);
        bank.dime(id,"1 1000",1001);
        assert bank.available(id)==1000;
    }
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("pixel-poker");
        var bank=new MineBank(dir);
        var rooms=new PokerRooms(bank);
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),d=UUID.randomUUID();
        fund(bank,a);
        assert !bank.reserve(List.of(a,b),1) && bank.available(a)==1000;
        assert !bank.reserve(List.of(a,a),1);
        fund(bank,b);
        long now=2000000;
        String code=call(rooms,a,"new 10",now)[3];
        assert code.length()==10;
        assert call(rooms,b,"join BAD",now)[1].equals("home");
        var lobby=call(rooms,b,"join "+code,now);
        String rev=call(rooms,a,lobby[2]+" ready",now)[2];
        var start=call(rooms,b,rev+" ready",now);
        assert start[1].equals("play") && start[2].equals(call(rooms,b,rev+" ready",now)[2]);
        assert bank.available(a)==0 && bank.available(b)==0;
        assert bank.dime(a,"withdraw 3 5",2001).message().startsWith("pLocked ");
        assert call(rooms,c,"join "+code,now)[1].equals("home");
        var first=call(rooms,a,"sync",now);
        assert first[14].equals("0") && !first[32].equals("-1") && first[41].equals("-1");
        assert start[59].equals("-1") && !start[32].equals("-1");
        assert call(rooms,b,start[2]+" -1",now)[2].equals(start[2]);
        var end=call(rooms,a,start[2]+" -1",now);
        assert end[1].equals("end") && bank.available(a)==995 && bank.available(b)==1005;
        assert call(rooms,a,start[2]+" -1",now)[1].equals("end") && bank.available(a)==995;
        assert bank.dime(b,"sync",2002).message().contains(" 5 1005 5 poker 1");
        var history=new MineBank(dir).pokerHistory(b,"h 1 0");
        var totals=PokerHistoryTest.totals(history);
        assert totals.get(PokerHistory.Metric.HANDS)==1 && totals.get(PokerHistory.Metric.BEST_PROFIT)==5;
        assert PokerHistoryTest.totals(bank.pokerHistory(b,"h 0 0")).get(PokerHistory.Metric.HANDS)==0;
        var profile=bank.dime(b,"profile",2002).message();
        var stats=DimeStats.decode(profile.substring(8,profile.indexOf("\n--\n")));
        assert stats.games[5].wins==1 && stats.games[DimeStats.ALL].rounds()==1;
        var legacy=new ArrayList<>(stats.encode().lines().toList());
        legacy.set(0,legacy.get(0).replace("v2","v1"));
        legacy.remove(6);
        legacy.set(7,legacy.get(7).substring(0,legacy.get(7).lastIndexOf(':')));
        var migrated=DimeStats.decode(String.join("\n",legacy));
        assert migrated.games[5].rounds()==0 && migrated.games[6].wins==1;
        assert migrated.sessions.getFirst().games[5]==0;
        rooms.tick(now+121000);
        assert call(rooms,b,"sync",now+121000)[1].equals("home");

        fund(bank,c); fund(bank,d);
        code=call(rooms,c,"new 10",now)[3];
        rev=call(rooms,d,"join "+code,now)[2];
        rev=call(rooms,c,rev+" ready",now)[2];
        start=call(rooms,d,rev+" ready",now);
        rooms.tick(now+30001);
        assert bank.available(c)==995 && bank.available(d)==1005;
        rooms.tick(now+31000);
        assert bank.available(d)==1005;
        assert bank.reserve(List.of(b,d),1);
        assert bank.available(b)==5;
        var recovered=new MineBank(dir);
        assert recovered.available(b)==1005 && recovered.available(d)==1005;
        assert new MineBank(dir).available(b)==1005;
        // A four-way all-in runs out the board even if all clients disconnect.
        rooms=new PokerRooms(recovered);
        UUID[] ids={UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID()};
        for (UUID id:ids) fund(recovered,id);
        code=call(rooms,ids[0],"new 10",now)[3];
        for (int i=1;i<4;i++) rev=call(rooms,ids[i],"join "+code,now)[2];
        for (UUID id:ids) rev=call(rooms,id,rev+" ready",now)[2];
        rev=call(rooms,ids[3],rev+" 1000",now)[2];
        for (int i=0;i<3;i++) rev=call(rooms,ids[i],rev+" 0",now)[2];
        for (int i=1;i<=5;i++) rooms.tick(now+1200*i);
        long total=0;
        for (var id:ids) {
            assert call(rooms,id,"sync",now+6100)[1].equals("end");
            total+=recovered.available(id);
        }
        assert total==4000;
        var bridge=new PokerRooms(recovered);
        UUID[] players={UUID.randomUUID(),UUID.randomUUID()};
        for (UUID id:players) fund(recovered,id);
        pixelpc.client.apps.dime.LobbyTest.multiplayer((seat,cmd)->{
            try { return bridge.play(players[seat],"Player"+seat,cmd,now); }
            catch (java.io.IOException bad) { throw new java.io.UncheckedIOException(bad); }
        });
        assert recovered.available(players[0])==995 && recovered.available(players[1])==1005;
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("Private poker: 2/4 seats, privacy, replay, escrow, payout, timeout, profile upgrade and recovery passed");
    }
}

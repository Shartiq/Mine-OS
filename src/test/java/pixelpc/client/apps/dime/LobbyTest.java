package pixelpc.client.apps.dime;

import java.nio.file.Files;

public final class LobbyTest {
    public static void main(String[] args) throws Exception {
        assert DimeMoney.bet("0,01")==1 && DimeMoney.bet("12345678912345.67")==1234567891234567L;
        assert DimeMoney.bet("9999999999999999.99")==999999999999999999L;
        assert DimeMoney.bet("10000000000000000")==0 && DimeMoney.bet("-2")==0;
        assert DimeMoney.parse("1,25")==125 && DimeMoney.parse("0.01")==1 && DimeMoney.parse("9.5")==950;
        assert DimeMoney.parse("99999999.99")==9999999999L && DimeMoney.format(125).equals("1.25 Ɛ");
        for (String bad:new String[]{"","0","-1","1.234","1e5","100000000"}) assert DimeMoney.parse(bad)==0;
        Lobby l=new Lobby();
        assert l.games().length==5;
        l.query="РУЛЕТ";
        assert l.games().length==1 && l.games()[0]==4;
        l.view(4);
        assert l.back() && l.game==-1 && l.query.equals("РУЛЕТ");
        assert l.back() && l.games().length==5;
        l.view(1); l.view(4); l.view(1);
        l.go(Lobby.RECENT);
        assert l.games().length==2 && l.games()[0]==1;
        l.go(Lobby.FAV);
        assert l.games().length==0;
        l.star(3); l.star(1); l.star(1);
        l.sound=false; l.compact=true; l.animations=false;
        var tmp=Files.createTempFile("dime-lobby",".properties");
        l.save(tmp);
        Lobby restored=new Lobby();
        restored.load(tmp);
        Files.delete(tmp);
        restored.go(Lobby.FAV);
        assert restored.games().length==1 && restored.games()[0]==3;
        assert !restored.sound && !restored.animations && restored.compact;
        System.out.println("Dime Casino: 5 covers, search, navigation, recents, favorites and settings OK");
    }
}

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
        var fields=new java.util.HashSet<Long>();
        for (int x=0;x<316;x++) for (int y=63;y<149;y++) fields.add(Wheel.at(x,y));
        fields.remove(0L);
        assert fields.equals(new java.util.HashSet<>(pixelpc.Roulette.FIELDS)):fields.size();
        for (int n=0;n<=36;n++) {
            double a=Wheel.angle(n,1)+Math.PI*2*pixelpc.Roulette.WHEEL.indexOf(n)/37;
            assert Math.abs(Math.cos(a)-1)<1e-10;
        }
        var wheel=new Wheel();
        assert wheel.add(10,80,100,150).isEmpty();
        assert wheel.add(10,80,50,150).isEmpty() && wheel.ticket().equals("0:150");
        assert wheel.add(42,80,1,150).equals("low");
        wheel.undo();
        assert wheel.total()==100 && wheel.ticket().equals("0:100");
        wheel.clear();
        assert wheel.total()==0 && wheel.ticket().isEmpty();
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

package pixelpc.client.apps.dime;

import java.nio.file.Files;

public final class LobbyTest {
    public static void multiplayer(java.util.function.BiFunction<Integer,String,String> server) {
        var one=new java.util.ArrayDeque<String>();
        var two=new java.util.ArrayDeque<String>();
        var a=new PrivatePoker(null,one::add);
        var b=new PrivatePoker(null,two::add);
        a.toggle(); b.toggle();
        a.tick(true,true); b.tick(true,true);
        a.receive(server.apply(0,one.remove()),true);
        b.receive(server.apply(1,two.remove()),true);
        a.click(320,102,96);
        a.receive(server.apply(0,one.remove()),true);
        b.type(a.copyCode());
        b.enter();
        b.receive(server.apply(1,two.remove()),true);
        a.receive(server.apply(0,"m sync"),true);
        a.click(150,194,96); b.click(150,194,96);
        a.receive(server.apply(0,one.remove()),true);
        b.receive(server.apply(1,two.remove()),true);
        a.receive(server.apply(0,"m sync"),true);
        assert a.playing() && b.playing();
        for (int i=0;i<27;i++) {
            a.tick(true,true);
            while (!one.isEmpty()) a.receive(server.apply(0,one.remove()),true);
        }
        a.click(133,202,96);
        a.receive(server.apply(0,one.remove()),true);
        b.receive(server.apply(1,"m sync"),true);
        assert a.finished() && b.finished();
    }
    public static void archive(String first,String last) {
        var requests=new java.util.ArrayDeque<String>();
        var review=new PokerReview(null,null,requests::add);
        review.open(false);
        assert requests.remove().equals("h 0 0");
        review.receive(first);
        var hand=PokerReview.Hand.parse(first.lines().skip(1).findFirst().orElseThrow());
        assert hand.table().seats()[0].award()==35 && hand.table().seats()[1].a()==-1;
        assert hand.actions().getLast().kind()==8;
        review.click(248,55,96);
        review.click(140,85,96);
        review.click(120,128,96);
        review.scroll(-1);
        assert requests.isEmpty();
        review.back();
        review.scroll(-1);
        assert requests.remove().equals("h 0 1");
        review.receive(last);
        review.click(365,33,96);
        assert requests.remove().equals("h 1 0");
        review.back();
        assert !review.visible;
    }
    private static void practice() {
        var server=pixelpc.HoldemTest.practiceServer();
        var wire=new java.util.ArrayDeque<String>();
        var table=new PokerTable(null,wire::add);
        table.click(252,53,96);
        assert table.settings;
        table.click(350,85,96);
        assert table.level==2;
        table.tick(true,true);
        assert wire.isEmpty();
        table.click(250,195,96);
        assert !table.settings;
        int hands=0, moves=0;
        for (int tick=0;tick<20000 && hands<30;tick++) {
            table.tick(true,tick%100<50);
            table.click(190,201,96); // call or check
            table.click(300,186,96); // next deal or choose a raise
            assert wire.size()<=1;
            if (!wire.isEmpty()) {
                String command=wire.remove();
                if (command.contains(" step")) assert command.endsWith(" step2");
                if (command.endsWith(" deal")) hands++;
                if (command.endsWith(" 0")) moves++;
                table.receive(server.apply(command),tick%100<50);
            }
        }
        assert hands==30 && moves>0;
        System.out.println("Poker table: 30 server deals, check/call, animation toggle and click lock passed");
    }
    private static void roundEffects() {
        var fx=new RoundEffects();
        long ms=1_000_000L;
        String[] results={"spun","cashed","dropped","settled","rolled"};
        for (int i=0;i<results.length;i++) {
            assert RoundEffects.gameFor(results[i])==i;
            fx.begin(i,1000,1150,100,150,true,0);
            assert fx.tick(i,true,1150,300*ms)==0;
            assert fx.display(1150,300*ms)==900;
            assert fx.tick(i,false,1150,400*ms)>0;
            assert fx.tick(i,false,1150,450*ms)==0;
            assert fx.display(1150,730*ms)==1025;
            assert fx.display(1150,1100*ms)==1150;
            assert fx.tick(i,false,1150,2000*ms)==0;
        }
        for (String status:new String[]{"ok","active","dealt","withdrawn","done","stale"})
            assert RoundEffects.gameFor(status)==-1;
        assert RoundEffects.gameFor("bust")==1;
        fx.begin(1,500,0,0,0,true,0);
        assert fx.display(0,120*ms)==250 && fx.tick(1,false,0,130*ms)==0;
        fx.begin(1,0,0,500,-500,true,0);
        assert fx.tick(1,false,0,ms)<.6f && fx.tick(1,false,0,120*ms)==0;
        fx.begin(3,0,500,500,0,true,0);
        assert fx.tick(3,false,500,ms)==1 && fx.display(500,330*ms)==500;
        fx.begin(0,100,500,100,400,false,0);
        assert fx.display(500,0)==500 && fx.tick(0,false,500,0)>0;
        fx.begin(2,10,Long.MAX_VALUE,10,Long.MAX_VALUE-10,true,0);
        assert fx.tick(2,false,Long.MAX_VALUE,300*ms)>0;
        assert fx.display(Long.MAX_VALUE,630*ms)>0 && fx.display(Long.MAX_VALUE,960*ms)==Long.MAX_VALUE;
        assert fx.tick(4,false,123,980*ms)==0 && fx.display(123,980*ms)==123;
        assert fx.tick(2,false,123,990*ms)==0;
        System.out.println("Dime effects: 5 games, delayed payouts, mute-independent counter, outcomes and navigation OK");
    }

    private static void autoSpin() {
        var series=new AutoSpin();
        for (int i=0;i<3;i++) {
            series.start(i,50);
            int sent=0;
            for (int tick=0;tick<2000;tick++) {
                if (!series.next(true,false,sent,50,1000)) continue;
                assert !series.next(true,false,sent,50,1000);
                series.receive("spun",++sent,50);
                for (int k=0;k<40;k++) assert !series.next(true,true,sent,50,1000);
            }
            assert !series.running() && sent==AutoSpin.SERIES[i];
        }
        series.start(1,50);
        assert !series.next(true,false,1,50,49) && !series.running();
        series.start(1,50);
        assert !series.next(false,false,1,50,1000) && !series.running();
        series.start(1,50);
        assert series.next(true,false,1,50,1000);
        series.receive("stale",2,50);
        assert !series.running();
        series.start(1,50);
        assert series.next(true,false,1,50,1000);
        series.receive("spun",3,50);
        assert !series.running();
        series.start(1,50);
        assert series.next(true,false,1,50,1000);
        series.stop();
        series.receive("spun",2,50);
        assert !series.next(true,false,2,50,1000);
        System.out.println("Auto spin: bounded series, reel lock, late reply, stop, balance and navigation passed");
    }
    public static void main(String[] args) throws Exception {
        autoSpin();
        practice();
        roundEffects();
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
        assert l.games().length==6;
        l.query="покер";
        assert java.util.Arrays.equals(l.games(),new int[]{5});
        l.query="РУЛЕТ";
        assert l.games().length==1 && l.games()[0]==4;
        l.view(4);
        assert l.back() && l.game==-1 && l.query.equals("РУЛЕТ");
        assert l.back() && l.games().length==6;
        l.view(1); l.view(4); l.view(1);
        l.go(Lobby.RECENT);
        assert l.games().length==2 && l.games()[0]==1;
        l.go(Lobby.FAV);
        assert l.games().length==0;
        l.star(3); l.star(1); l.star(1);
        l.botLevel=2; l.sound=false; l.compact=true; l.animations=false;
        var tmp=Files.createTempFile("dime-lobby",".properties");
        l.save(tmp);
        Lobby restored=new Lobby();
        restored.load(tmp);
        Files.delete(tmp);
        restored.go(Lobby.FAV);
        assert restored.games().length==1 && restored.games()[0]==3;
        assert restored.botLevel==2 && !restored.sound && !restored.animations && restored.compact;
        System.out.println("Dime Casino: 6 covers, search, navigation, recents, favorites and settings OK");
    }
}

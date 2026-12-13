package pixelpc.client.apps.mine;

import java.nio.file.Files;
import java.io.IOException;

public final class MineTest {
    public static void main(String[] args) throws IOException {
        var m=new Mine(0);
        assert !m.buy(0) && !m.descend();
        for(int i=0;i<9;i++) assert m.strike()==1;
        assert m.strike()==5 && m.balance()==14;
        assert m.buy(0) && m.balance()==4 && m.perClick()==2;
        while(m.balance()<25) m.strike();
        assert m.buy(1) && m.perSecond()==1;
        assert m.advance(999)==0 && m.advance(1200)==1;
        var file=Files.createTempFile("mine-test",".properties");
        try {
            m.save(file);
            var restored=Mine.load(file,1200);
            assert restored.balance()==m.balance() && restored.streak()==m.streak();
            long offline=restored.advance(86400000);
            long active=0;
            for(int i=2;i<=28801;i++) active+=m.advance(i*1000L);
            assert active==offline && restored.advance(86400000)==0;
            assert m.layer()==4 && m.descend() && m.perClick()==2;
            assert m.perSecond()==0 && m.balance()==0 && m.total()==0;
            assert !m.descend();
            Files.writeString(file,"balance=broken");
            try { Mine.load(file,1200); throw new AssertionError(); }
            catch (IOException expected) { assert Files.readString(file).equals("balance=broken"); }
        } finally { Files.deleteIfExists(file); }
        System.out.println("Mine progression, bonus, upgrades, offline cap, reset and saves passed");
    }
}

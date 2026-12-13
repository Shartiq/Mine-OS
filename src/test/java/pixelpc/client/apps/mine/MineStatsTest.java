package pixelpc.client.apps.mine;

import java.nio.file.Files;
import java.util.Properties;
import static pixelpc.client.apps.mine.MineStats.Medal.*;

public class MineStatsTest {
    public static void main(String[] args) throws Exception {
        var notices=new MedalNotices(new MineStats(1,0,0,0));
        var unlocked=new MineStats(100,10000,0,0);
        assert notices.current()==null;
        assert notices.update(unlocked) && notices.current()==RHYTHM;
        assert !notices.update(unlocked);
        for(int i=0;i<100;i++) notices.tick(false);
        assert notices.remaining()==MedalNotices.DURATION;
        for(int i=0;i<MedalNotices.DURATION;i++) notices.tick(true);
        assert notices.current()==GOLD;
        for(int i=0;i<MedalNotices.DURATION;i++) notices.tick(true);
        assert notices.current()==null && !notices.update(unlocked);
        assert new MedalNotices(unlocked).current()==null;
        var dir=Files.createTempDirectory("steamine-test");
        var file=dir.resolve("mine.properties");
        try {
            Mine game=Mine.load(file,0);
            assert !game.stats().earned(FIRST);
            assert !game.buy(0) && game.stats().upgrades()==0;
            for(int i=0;i<99;i++) game.strike();
            assert game.stats().earned(FIRST) && !game.stats().earned(RHYTHM);
            game.strike();
            assert game.stats().earned(RHYTHM);
            assert game.buy(1);
            long before=game.stats().mined();
            assert game.advance(10000)>0;
            assert game.stats().mined()>before && game.stats().strikes()==100;
            while(game.total()<game.goal()) game.strike();
            for(int i=0;i<9;i++) assert game.buy(0);
            var prior=game.stats();
            assert prior.earned(ENGINEER) && prior.earned(GOLD);
            assert !prior.earned(DEPTH) && game.descend();
            assert game.stats().earned(DEPTH) && !game.stats().earned(EXPERT);
            assert game.total()==0 && game.stats().mined()==prior.mined();
            game.save(file);
            assert Mine.load(file,10000).stats().equals(game.stats());
            var legacy=new Properties();
            try(var in=Files.newInputStream(file)) { legacy.load(in); }
            legacy.remove("strikes");
            legacy.remove("mined");
            legacy.remove("upgrades");
            legacy.setProperty("total","123");
            legacy.setProperty("level0","3");
            try(var out=Files.newOutputStream(file)) { legacy.store(out,"legacy"); }
            Mine old=Mine.load(file,10000);
            assert old.stats().equals(new MineStats(0,123,3,1));
            old.strike();
            old.save(file);
            assert Mine.load(file,10000).stats().equals(old.stats());
            assert new MineStats(0,0,0,12).earned(EXPERT);
            System.out.println("Mine stats, medals, offline income and legacy saves OK");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }
}

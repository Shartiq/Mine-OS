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
            String backup=game.exportSave();
            assert backup.length()<=1024;
            assert Mine.importSave(backup,1000).stats().equals(game.stats());
            try {
                Mine.importSave(backup.replace("strikes=99","strikes=-1"),1000);
                throw new AssertionError("Corrupt cloud save accepted");
            } catch (java.io.IOException expected) {}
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
            legacy.remove("statsVersion");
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
            var expected=old.stats();
            Files.writeString(file,Files.readString(file).replace("strikes=1","strikes=broken"));
            Mine restored=Mine.load(file,10000);
            assert restored.recovered() && restored.stats().equals(expected);
            assert Files.readString(file).contains("broken"); // inspecting stats is read-only
            restored.save(file);
            assert !Mine.load(file,10000).recovered();
            Files.writeString(file,"statsVersion=2");
            try {
                Mine.load(file,10000);
                throw new AssertionError("Newer save replaced by older backup");
            } catch (java.io.IOException unsupported) {
                assert Files.readString(file).equals("statsVersion=2");
            }
            Files.delete(file);
            assert Mine.load(file,10000).stats().equals(expected);
            Files.writeString(file,"bad primary");
            Files.writeString(Mine.backup(file),"bad backup");
            try {
                Mine.load(file,10000);
                throw new AssertionError("Corrupt saves were silently reset");
            } catch (java.io.IOException expectedFailure) {
                assert Files.readString(file).equals("bad primary");
                assert Files.readString(Mine.backup(file)).equals("bad backup");
            }
            System.out.println("Backup recovery and double corruption OK");
            System.out.println("Mine stats, medals, offline income and legacy saves OK");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(Mine.backup(file));
            Files.deleteIfExists(dir);
        }
    }
}

package pixelpc.client;

import java.nio.file.Files;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Drive;

public class DesktopToolsTest {
    private static class Demo implements DesktopApp {
        public String title() { return "Minecord"; }
        public void render(GuiGraphicsExtractor g,int x,int y) {}
        public void icon(GuiGraphicsExtractor g) {}
    }
    public static void main(String[] args) throws Exception {
        var app=new Demo();
        var apps=List.<DesktopApp>of(app);
        var dir=Files.createTempDirectory("window-layout");
        var path=dir.resolve("first.properties");
        var session=new AppSession(apps,i->{},new WindowLayout(path));
        session.open(app);
        assert session.dock(262);
        var right=session.frame(app).box;
        assert right.x()==212 && right.w()==212;
        assert session.dock(265) && session.frame(app).maximized();
        session=new AppSession(apps,i->{},new WindowLayout(path));
        session.open(app);
        assert session.frame(app).maximized();
        assert session.dock(264) && session.frame(app).box.equals(right);
        assert session.dock(264) && session.tabs.selected==null;
        session.open(app);
        assert session.dock(263) && session.frame(app).box.x()==0;
        var guest=new WindowLayout(null);
        var f=guest.create(app,0);
        assert !f.box.equals(right);
        f.dock(WindowFrame.RIGHT);
        guest.remember(app,f);
        assert !guest.create(app,0).box.equals(right);
        f.restore("-1,0,300,200,1");
        f.restore("2147483647,0,250,200,1");
        f.restore("malformed");
        assert f.box.equals(right);
        Files.delete(path);
        Files.delete(dir);

        var drive=new Drive();
        drive.load();
        assert drive.put(0,0,"Работа",true).isEmpty();
        assert drive.put(0,0,"Отчёт",false).isEmpty();
        drive.select(3);
        drive.edit("Документ");
        drive.save();
        assert drive.put(3,2,drive.get(3).name(),false).isEmpty();
        assert drive.get(3).body().equals("Документ");
        assert drive.put(0,0,"Отчёт",false).isEmpty();
        assert drive.put(4,2,drive.get(4).name(),false).equals("duplicate");
        assert drive.get(4).parent()==0;
        assert drive.trash(4).isEmpty();
        var search=new QuickSearch();
        search.rebuild(apps,drive);
        search.type("оТчЕт");
        assert search.results.size()==1 && search.results.getFirst().entry().id()==3;
        assert search.results.getFirst().path().equals("/Работа/");
        search.type("🌲");
        assert search.results.isEmpty();
        search.backspace();
        assert search.results.size()==1;
        search.filter("MINE");
        assert search.results.getFirst().app()==app;
        search.filter("отчет");
        assert drive.trash(2).isEmpty();
        search.rebuild(apps,drive);
        assert search.results.isEmpty();
        search.rebuild(apps,new Drive());
        assert search.results.isEmpty();
        for (int i=0;i<12;i++) assert drive.put(0,0,"A"+i,false).isEmpty();
        search.rebuild(apps,drive);
        search.filter("a");
        search.move(99);
        assert search.selected==11 && search.first==6;
        search.move(-99);
        assert search.selected==0 && search.first==0;
        System.out.println("Search, folder moves, layout restore and keyboard docking passed");
    }
}

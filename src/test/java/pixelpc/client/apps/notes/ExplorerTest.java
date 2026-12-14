package pixelpc.client.apps.notes;

import net.minecraft.client.input.KeyEvent;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.files.App;

public class ExplorerTest {
    public static void main(String[] args) {
        var drive=new Notes();
        var app=new App(new DesktopApp.Context(null,null,null,null));
        int[] opened={0};
        app.bind(drive,()->opened[0]=drive.current());
        app.open();
        var enter=new KeyEvent(257,0,0);
        app.click(80,76);
        app.type("Docs");
        app.key(enter);
        app.key(enter);
        app.click(80,56);
        app.type("First");
        app.click(270,144);
        app.key(enter);
        assert opened[0]==3;
        drive.edit("Hello");
        app.key(new KeyEvent(291,0,0));
        app.type("New");
        app.key(enter);
        assert drive.get(3).name().equals("New.txt");
        app.key(new KeyEvent(88,0,2));
        app.click(170,30);
        app.key(new KeyEvent(86,0,2));
        assert drive.get(3).parent()==0 && drive.get(3).body().equals("Hello");
        app.click(80,180);
        app.key(new KeyEvent(256,0,0));
        assert drive.get(3)!=null;
        app.click(80,180);
        app.click(260,145);
        assert drive.trashed(3) && drive.current()==1;
        app.click(360,31);
        app.click(210,55);
        app.key(enter);
        assert !drive.trashed(3) && drive.get(3).body().equals("Hello");
        app.desktopAction(3,"rename");
        app.type("Recovered");
        app.key(enter);
        assert drive.get(3).name().equals("Recovered.txt");
        app.desktopAction(3,"delete");
        app.key(enter);
        app.folder(pixelpc.Drive.BIN);
        app.click(80,95);
        app.key(new KeyEvent(256,0,0));
        assert drive.trashed(3);
        app.click(80,95);
        app.key(enter);
        assert drive.get(3)==null && drive.get(1)!=null;
        var target=new Notes();
        target.load();
        drive.select(1);
        drive.edit("From main PC");
        app.folder(0);
        app.click(210,76);
        app.key(new KeyEvent(67,0,2));
        app.volume(target,()->{},drive);
        app.key(new KeyEvent(86,0,2));
        assert target.get(2)==null; // Both volumes contain Notes.txt. No overwrite.
        assert target.get(1).body().isEmpty();
        assert drive.put(1,0,"Transfer",false).isEmpty();
        app.volume(drive,()->{},target);
        app.click(210,76);
        app.click(292,31);
        app.volume(target,()->{},drive);
        app.key(new KeyEvent(86,0,2));
        assert target.get(2).body().equals("From main PC");
        assert drive.get(1).body().equals("From main PC");
        System.out.println("Explorer clicks, shortcuts, rename, move and delete passed");
    }
}

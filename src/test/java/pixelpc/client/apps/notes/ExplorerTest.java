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
        assert drive.get(3)==null && drive.current()==1;
        System.out.println("Explorer clicks, shortcuts, rename, move and delete passed");
    }
}

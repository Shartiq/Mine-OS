package pixelpc.client.apps.minebank;

import java.util.*;

public class BankAppTest {
    public static void main(String[] args) {
        assert App.cents("0,01")==1 && App.cents("12.5")==1250 && App.cents("2.999")==0;
        var app=new App(null);
        var sent=new ArrayList<String>();
        app.bind(UUID.randomUUID(),sent::add);
        app.focus(true);
        assert sent.equals(List.of("sync"));
        app.response("ok Alex 1250 9 0 0 18 15");
        app.click(50,126);
        app.type("Bobby");
        app.click(180,123);
        app.type("1,25");
        app.click(301,161);
        assert sent.size()==1;
        app.click(180,161);
        app.click(301,161);
        app.click(301,161);
        app.click(301,161);
        assert sent.equals(List.of("sync","send 9 Bobby 125"));
        app.response("done Alex 1125 10 0 0 18 15\n100 send Bobby -125");
        app.click(35,154);
        app.type("33");
        app.click(285,160);
        assert sent.getLast().equals("job 10 33");
        app.response("done Alex 1325 11 0 60 22 33");
        app.click(210,80);
        assert sent.getLast().equals("daily 11");
        for (int i=0;i<201;i++) app.tick(true);
        app.click(220,80);
        assert sent.size()==4;
        app.click(34,190);
        assert sent.getLast().equals("sync");
        System.out.println("MineBank review, cancel, double click, earnings and timeout passed");
    }
}

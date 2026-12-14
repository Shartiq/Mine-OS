package pixelpc.client.apps.minebank;

import java.util.*;

public class BankAppTest {
    public static void main(String[] args) {
        assert App.cents("0,01")==1 && App.cents("12.5")==1250 && App.cents("2.999")==0;
        var app=new App(null);
        var sent=new ArrayList<String>();
        app.bind(UUID.randomUUID(),sent::add);
        String extra=" 0".repeat(7);
        String empty=" 0".repeat(14)+extra;
        app.focus(true);
        assert sent.equals(List.of("sync"));
        app.response("ok Alex 1250 9 0 0 18 15"+empty);
        app.click(50,110);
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
        app.response("done Alex 1125 10 0 0 18 15"+empty+"\n100 send Bobby -125");
        app.click(35,130);
        app.type("33");
        app.click(285,160);
        assert sent.getLast().equals("job 10 accountant 33");
        app.response("done Alex 1325 11 0 60 22 33"+empty);
        app.click(210,60);
        assert sent.getLast().equals("daily 11");
        for (int i=0;i<201;i++) app.tick(true);
        app.click(220,60);
        assert sent.size()==4;
        app.click(34,190);
        assert sent.getLast().equals("sync");
        app.response("ok Alex 1325 11 0 60 22 33"+empty);
        app.onCheckout(()->app.focus(true));
        app.checkout(pixelpc.BankRules.Product.gold);
        app.response("ok Alex 1325 11 0 60 22 33"+empty);
        app.click(300,167);
        app.click(180,158);
        assert sent.getLast().equals("card 11 0 issue");
        String issued=" 0 0 0 1234 0 2000 0 0 0 0 0 0 0 0"+extra;
        app.response("done Alex 1325 12 0 60 22 33"+issued);
        app.click(210,181);
        app.click(300,167);
        assert sent.getLast().equals("pay 12 0 gold");
        app.response("done Alex 525 13 0 60 22 33 0 0 0 1234 0 2000 0 0 0 0 1 0 0 0"+extra);
        assert app.owns(pixelpc.BankRules.Product.gold);
        app.click(45,168);
        app.click(333,60);
        app.type("2,20");
        int before=sent.size();
        app.click(305,170);
        assert sent.size()==before;
        app.click(305,170);
        assert sent.getLast().equals("term 13 220");
        app.response("done Alex 305 14 0 0 22 33"+empty);
        app.click(45,130);
        app.click(350,34);
        app.click(250,180);
        app.click(310,168);
        var sorter=new pixelpc.WorkShift(pixelpc.BankRules.Career.sorter,22,33,0);
        String proof=pixelpc.WorkShiftTest.solve(sorter);
        for (char pad:proof.toCharArray()) {
            int key=pad-'0';
            app.click(75+88*(key%2),73+88*(key/2));
        }
        app.click(352,190);
        assert sent.getLast().equals("job 14 sorter "+proof):sent;
        System.out.println("MineBank review, cancel, double click, earnings and timeout passed");
    }
}

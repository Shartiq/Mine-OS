package pixelpc.client;

import java.util.UUID;
import net.minecraft.client.input.KeyEvent;

public final class DataNoticeTest {
    private static KeyEvent key(int code) { return new KeyEvent(code,0,0); }

    public static void main(String[] args) {
        for (boolean terminal:new boolean[]{false,true}) {
            var login=new LoginPanel(null,UUID.randomUUID(),terminal);
            login.click(50,210);
            login.type("ignored");
            login.click(212,180);
            login.click(310,205);
            login.key(key(257));
            assert !login.closeNotice() : "Next then Enter should close";

            // Input reaching the form would mark it started and prevent quick selection.
            login.saved("Player1||locked");
            login.key(key(290));
            login.key(key(262));
            login.key(key(263));
            login.key(key(257));
            assert login.escape() : "Enter on page one should leave page two open";
            assert login.escape() : "Saved profile must still be selected";
            assert !login.escape();

            login.click(50,210);
            login.click(70,202);
            assert !login.closeNotice();
            login.type("User");
            login.key(key(290));
            login.click(205,205);
            assert login.closeNotice() : "Click outside buttons must stay in the notice";
        }
        System.out.println("Data notice navigation and login isolation passed");
    }
}

package pixelpc.client.apps.mineium;

import java.util.ArrayList;
import java.util.UUID;
import pixelpc.Bimine.Coin;

public final class BiminePageTest {
    public static void main(String[] args) {
        var requests=new ArrayList<String>();
        var page=new BiminePage(null);
        page.tick(true);
        assert requests.isEmpty();
        page.bind(UUID.randomUUID(),requests::add);
        page.tick(true);
        assert requests.removeFirst().equals("bi:sync");
        StringBuilder market=new StringBuilder();
        for (var c:Coin.values()) market.append("\n0 0:").append(c.initial).append(":0");
        page.response("sync Alice 888 0 0 false 0 0"+market);
        page.click(260,60);
        page.click(199,133);
        assert requests.removeFirst().equals("bi:open 0 0 0 1");
        page.response("ok Alice 888 0 1 true 0 0"+market);
        page.click(120,118);
        page.type("5,00");
        page.click(150,168);
        assert requests.isEmpty();
        page.click(150,168);
        assert requests.removeFirst().equals("bi:in 1 0 10000 500");
        page.response("ok Alice 388 500 2 true 0 0"+market);
        page.click(140,61);
        page.scroll(-1);
        page.click(130,82);
        page.click(301,118);
        page.type("0,010");
        page.click(301,172);
        for (int i=0;i<80;i++) page.tick(true);
        assert requests.isEmpty();
        page.click(301,172);
        assert requests.removeFirst().equals("bi:buy 2 0 10000 10");
        page.response("stale Alice 388 500 2 true 0 0"+market);
        page.click(301,172);
        assert requests.isEmpty();
        assert page.key(256);
        page.click(380,60);
        page.tick(true);
        assert requests.removeFirst().equals("bi:profile Alice");
        page.response("profile Alice true false 0 0:0 0:0 0:0 0:0 0:0\n");
        page.click(350,80);
        assert requests.removeFirst().equals("bi:privacy 2 0 0 2");
        page.response("ok Alice 388 500 3 true 0 0 1"+market);
        page.click(80,80);
        page.type("Bob");
        page.key(257);
        assert requests.removeFirst().equals("bi:profile Bob");
        page.response("profile Bob false true -42 1:46 0:0 0:0 0:0 0:0\n100:46");
        page.click(350,80);
        page.click(150,168);
        assert requests.isEmpty();
        page.tick(false);
        assert requests.isEmpty();
        System.out.println("Bimine page: MineID, registration, scroll, decimal input, confirmation and stale quote OK");
    }
}

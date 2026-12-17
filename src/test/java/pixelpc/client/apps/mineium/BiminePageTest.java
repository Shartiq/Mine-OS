package pixelpc.client.apps.mineium;

import java.util.ArrayList;
import java.util.UUID;
import pixelpc.Bimine.Coin;

public final class BiminePageTest {
    public static void main(String[] args) {
        var menu=new Services();
        menu.toggle(Services.GRID);
        for (int i=0;i<9;i++) assert menu.hit(249+i%3*62,95+i/3*44)==i;
        assert menu.hit(217,100)==-1 && menu.hit(405,100)==-1 && menu.hit(230,206)==-1;
        menu.scroll(-1);
        menu.scroll(-1);
        assert menu.hit(249,95)==3 && menu.hit(373,183)==11;
        menu.toggle(Services.ACCOUNT);
        assert menu.hit(280,124)==0 && menu.hit(280,95)==-1;
        menu.toggle(Services.ACCOUNT);
        assert !menu.open() && menu.hit(280,124)==-1;
        System.out.println("Mineium launcher: 12 services, scroll, dismissal and account action passed");
        var requests=new ArrayList<String>();
        var mailReady=new java.util.concurrent.atomic.AtomicBoolean();
        var page=new BiminePage(null,mailReady::get,()->requests.add("inbox"));
        page.tick(true);
        assert requests.isEmpty();
        page.bind(UUID.randomUUID(),requests::add);
        page.tick(true);
        assert page.showProgress();
        assert requests.removeFirst().equals("bi:sync");
        StringBuilder market=new StringBuilder();
        for (var c:Coin.values()) market.append("\n0 0:").append(c.initial).append(":0");
        page.response("sync Alice 888 0 0 false 0 0"+market);
        page.click(260,60);
        page.click(199,114);
        assert requests.removeFirst().equals("inbox");
        mailReady.set(true);
        page.click(199,114);
        assert requests.removeFirst().equals("bi:mail");
        page.response("no-mail");
        page.click(199,133);
        assert requests.removeFirst().equals("bi:open 0 0 0 1");
        page.response("ok Alice 888 0 1 true 0 0"+market);
        page.click(120,118);
        page.type("5,00");
        for (int i=0;i<60;i++) page.tick(true);
        assert requests.removeFirst().equals("bi:sync") && !page.showProgress();
        page.click(150,168);
        page.response("sync Alice 888 0 1 true 0 0"+market);
        assert requests.isEmpty();
        page.click(150,168);
        assert page.showProgress();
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
        String stats="sync Alice 388 500 3 true 0 0 1 0:0:0:0:0:500:bull"
            +" 0:0:0:0:0:0:pump:2:5:10:3:6:12".repeat(5)+market.toString().replace("0 0:10000:0","12 0:9988:0");
        page.click(200,60);
        for (int side=0;side<2;side++) {
            for (int i=0;i<3;i++) {
                page.response(stats);
                page.click(300+62*side,100);
                page.click(300+41*i,136);
                assert requests.isEmpty();
                page.click(301,172);
                assert requests.isEmpty();
                page.click(301,172);
                int qty=new int[]{2,5,10,3,6,12}[side*3+i];
                assert requests.removeFirst().equals("bi:"+(side==0?"buy":"sell")+" 3 0 9988 "+qty);
            }
        }
        page.response(stats);
        page.click(300,100);
        page.click(382,136);
        page.response(stats.replace(":5:10:",":5:9:"));
        page.click(301,172);
        page.click(301,172);
        assert requests.removeFirst().equals("bi:buy 3 0 9988 9");
        page.tick(false);
        assert requests.isEmpty();
        System.out.println("Bimine page: MineID, registration, scroll, decimal input, confirmation and stale quote OK");
    }
}

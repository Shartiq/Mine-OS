package pixelpc.client.apps.mineium;

public final class BrowserTest {
    public static void main(String[] args) {
        if (!Mineium.resolve("Example.org/Case").equals("https://Example.org/Case")
                || !Mineium.resolve("http://example.org").equals("http://example.org")
                || !Mineium.resolve("mine os").endsWith("q=mine+os")
                || Mineium.http("file:///test")
                || Mineium.http("javascript:alert(1)")
                || Mineium.http("https://name:secret@example.org")) throw new AssertionError();
        assert Mineium.homeLink(80,80)==6 && Mineium.homeLink(190,90)==5 && Mineium.homeLink(306,111)==7;
        assert Mineium.homeLink(183,80)==-1 && Mineium.homeLink(238,138)==-1 && Mineium.homeLink(80,171)==-1;
        assert Mineium.homeLink(80,139)==1 && Mineium.homeLink(400,205)==4;
        System.out.println("Mineium navigation passed");
    }
}

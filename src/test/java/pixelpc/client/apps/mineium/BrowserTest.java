package pixelpc.client.apps.mineium;

public final class BrowserTest {
    public static void main(String[] args) {
        if (!Mineium.resolve("Example.org/Case").equals("https://Example.org/Case")
                || !Mineium.resolve("http://example.org").equals("http://example.org")
                || !Mineium.resolve("mine os").endsWith("q=mine+os")
                || Mineium.http("file:///test")
                || Mineium.http("javascript:alert(1)")
                || Mineium.http("https://name:secret@example.org")) throw new AssertionError();
        System.out.println("Mineium navigation passed");
    }
}

package pixelpc.client;

public class AppTabsTest {
    public static void main(String[] args) {
        var tabs=new AppTabs<String>();
        String[] names={"chat","music","web","calc","mine","notes"};
        for (String s:names) {
            assert tabs.select(s);
            assert tabs.left(0)>58 && tabs.left(tabs.size())<=247;
            assert tabs.hit(57)==-1 && tabs.hit(247)==-1;
            for (int i=0;i<tabs.size();i++) {
                assert tabs.hit(tabs.left(i))==i;
                assert tabs.hit(tabs.left(i+1)-.1)==i;
            }
        }
        assert !tabs.select(names[0]) && tabs.size()==6;
        assert tabs.cycle(-1)==names[5];
        tabs.close(names[0]);
        assert tabs.selected==names[1];
        tabs.close(names[4]);
        assert tabs.selected==names[1];
        tabs.select(null);
        assert tabs.cycle(1)==names[1] && tabs.cycle(-1)==names[5];
        for (String name:names) tabs.close(name);
        assert tabs.size()==0 && tabs.cycle(1)==null;
        System.out.println("Tabs passed");
    }
}

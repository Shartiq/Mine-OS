package pixelpc;

import static pixelpc.TvBulletin.*;

public final class TvBulletinTest {
    public static void main(String[] args) {
        for (int climate:new int[]{RAIN,SNOW}) {
            assert weather(climate,false,false,true,0,1800).equals(new TvBulletin(4,CLEAR,climate,1800));
            assert weather(climate,true,false,true,0,200).equals(new TvBulletin(4,climate,CLEAR,200));
            assert weather(climate,true,true,true,0,200).equals(new TvBulletin(4,STORM,CLEAR,200));
            assert weather(climate,false,false,true,400,1).equals(new TvBulletin(4,CLEAR,CLEAR,400));
            assert weather(climate,true,false,false,0,80).second()==-1;
            assert weather(climate,false,false,true,0,0).second()==-1;
        }
        for (int type:new int[]{DRY,UNAVAILABLE}) {
            var report=weather(type,true,true,true,0,40);
            assert report.status()==type && report.second()==-1;
            assert report.equals(parse(report.encode()));
        }
        for (int i=0;i<=2;i++) {
            var report=new TvBulletin(3,i,24,2);
            assert report.equals(parse(report.encode()));
        }
        for (String invalid:new String[]{"","1 0 0 0","4 8 0 0","3 0 -1 0","3 1 x 1","4 1 0 -2","4 0 0 0 9"})
            assert parse(invalid)==null;
        System.out.println("Village bulletins, weather timers, fixed weather, snow and invalid data passed");
    }
}

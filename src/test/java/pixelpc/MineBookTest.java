package pixelpc;

// Run with -ea. CPU + GPU samples match an active game in TaskManager.
public class MineBookTest {
    public static void main(String[] args) {
        int previousBoot=999, previousApp=999, previousGame=999, previousTrip=0;
        for (MineBook model:MineBook.values()) {
            var pc=model.specs;
            assert PcSpecs.unpack(pc.pack()).equals(pc);
            int boot=pc.bootTicks(), app=pc.launch(false,2,1).ticks(), game=pc.launch(true,2,6).ticks();
            assert boot<previousBoot && app<previousApp && game<previousGame;
            previousBoot=boot;
            previousApp=app;
            previousGame=game;
            var heat=new MineBook.Heat();
            int load=switch(model) {case GO->105; case ONE->72; case PRO->53;};
            int seconds=0;
            while (!heat.locked() && seconds<300) heat.sample(model,load,++seconds*20L);
            assert heat.degrees()==100 && heat.locked() && seconds>previousTrip;
            previousTrip=seconds;
            var moved=new MineBook.Heat();
            moved.restore(heat.raw(),heat.time(),heat.locked());
            moved.cool(heat.time()+160);
            assert moved.degrees()==68 && moved.locked();
            moved.cool(heat.time()+180);
            assert moved.degrees()==64 && !moved.locked();
            moved.cool(heat.time()+2000);
            assert moved.degrees()==32;
            for (int i=1;i<=600;i++) moved.sample(model,5,heat.time()+2000+i*20L);
            assert !moved.locked() && moved.degrees()<45;
            System.out.printf("%s boot=%d app=%d game=%d ticks, trip=%ds%n",model,boot,app,game,seconds);
        }
    }
}

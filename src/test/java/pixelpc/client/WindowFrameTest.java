package pixelpc.client;

public class WindowFrameTest {
    public static void main(String[] args) {
        for (var kind:DesktopApp.Window.values()) {
            var f=new WindowFrame(kind,1);
            f.show(1);
            assert f.reveal(1)==0 && f.reveal(80000000)>0 && f.reveal(80000000)<1 && f.reveal(155000001)==1;
            f.settle();
            assert f.reveal(2)==1;
            if (f.maximized()) f.toggle();
            var original=f.box;
            f.begin(WindowFrame.MOVE,original.x()+30,original.y()+8);
            f.drag(180,100);
            assert f.box.bottom()<=220 && f.box.right()<=424;
            f.finish(true);
            assert f.box.equals(original);
            f.begin(WindowFrame.SIZE,original.right()-2,original.bottom()-2);
            f.drag(-100,-100);
            f.finish(false);
            assert f.box.w()==164 && f.box.h()==108;
            var small=f.box;
            f.toggle();
            assert f.maximized() && f.content(50,80) && !f.content(50,10);
            f.toggle();
            assert f.box.equals(small);
            for (int side:new int[]{0,424}) {
                f.begin(WindowFrame.MOVE,f.box.x()+12,f.box.y()+5);
                f.drag(side,50);
                assert f.preview()!=null;
                f.finish(false);
                var b=f.box;
                assert b.w()==212 && b.h()==220 && b.x()==side/2;
                assert f.grip(b.right()-4,216) && !f.content(b.right()-4,216);
                assert f.title(b.x()+15,10) && !f.title(b.right(),10);
                for (int i=0;i<100;i++) {
                    double x=(i+0.5)*f.baseWidth/100, y=(i+0.5)*193/100;
                    assert Math.abs(f.localX(b.x()+2+x*f.scaleX())-x-f.origin)<0.001;
                    assert Math.abs(f.localY(17+y*f.scaleY())-y-21)<0.001;
                }
            }
            f.begin(WindowFrame.MOVE,250,8);
            f.drag(240,0);
            f.finish(false);
            assert f.maximized();
            f.begin(WindowFrame.MOVE,200,8);
            f.drag(160,45);
            f.finish(false);
            assert !f.maximized() && f.box.w()==212;
        }
        System.out.println("Window hit tests, drag, resize, snap, cancel and restore passed");
    }
}

package pixelpc.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import pixelpc.*;
import pixelpc.client.apps.minecord.App;

public class PipSessionTest {
 static java.lang.reflect.Field field(Object o,String name) throws Exception {
   var f=o.getClass().getDeclaredField(name); f.setAccessible(true); return f;
 }
 public static void main(String[] args) throws Exception {
   var app=new App(new DesktopApp.Context(new Minecraft(),net.minecraft.core.BlockPos.ZERO,UUID.randomUUID(),UUID.randomUUID()));
   var panel=field(app,"panel").get(app);
   var feeds=field(panel,"feeds").get(panel);
   var controls=(CallControls)field(panel,"controls").get(panel);
   var session=new AppSession(List.of(app),view->{});
   session.open(app);
   app.receive(new Control("voice","test",""));
   session.minimize();
   assert !app.backgroundVideo() && !app.previewHit(350,150);
   session.open(app);
   var id=UUID.randomUUID();
   var add=feeds.getClass().getDeclaredMethod("add",VideoFrame.class,int.class);
   add.setAccessible(true);
   add.invoke(feeds,new VideoFrame(id,"test",new byte[VideoFrame.SIZE]),0);
   controls.mute();
   controls.deafen();
   for(int i=0;i<20;i++) {
     session.minimize();
     assert app.backgroundVideo() && app.previewHit(350,150) && !app.previewHit(350,220);
     for (int[] size:new int[][]{{436,252},{854,480},{1280,720},{1920,1080}}) {
       float scale=Math.min(size[0]/436f,size[1]/252f);
       for (int[] point:new int[][]{{318,131},{416,199},{315,140},{340,201}}) {
         double px=(size[0]-424*scale)/2+point[0]*scale;
         double py=(size[1]-240*scale)/2+point[1]*scale;
         assert app.previewHit((px-size[0]/2.0)/scale+212,(py-size[1]/2.0)/scale+120)==(point[0]>=317 && point[1]<200);
       }
     }
     assert controls.muted() && controls.deaf();
     assert field(panel,"camera").get(panel)==null;
     app.restoreVideo();
     session.open(app);
     assert !app.backgroundVideo() && session.tabs.selected==app && session.tabs.size()==1;
     assert field(panel,"voice").get(panel).equals("test");
   }
   session.minimize();
   app.receive(new Control("cameraStop",id.toString(),"test"));
   assert !app.previewHit(350,150);
   session.open(app);
   add.invoke(feeds,new VideoFrame(id,"test",new byte[VideoFrame.SIZE]),1);
   session.minimize();
   session.dispose();
   assert !app.backgroundVideo() && !app.previewHit(350,150);
   assert field(panel,"voice").get(panel).equals("");
   System.out.println("PASS: audio-only, remote feed, 20 minimize/restore cycles, mute/deafen, camera stop, dispose");
 }
}

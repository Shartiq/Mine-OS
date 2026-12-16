package pixelpc.client.apps.notes;

import pixelpc.Drive;

public final class EditorTest {
    public static void main(String[] args) throws Exception {
        var drive=new Drive();
        drive.load();
        var e=new Editor(String::length,5);
        e.sync(drive);
        e.insert("абвгде\r\n\ncat");
        assert e.lines.size()==4 && e.line(e.lines.get(2)).isEmpty();
        e.place(0,false);
        e.navigate(269,false,false);
        assert e.row()==0 && e.caret==5;
        e.point(0,2,false);
        e.point(1,1,true);
        assert e.selection().equals("вгде");
        e.insert("!");
        assert drive.text.equals("аб!\n\ncat");
        e.history(false);
        assert e.selection().equals("вгде");
        e.history(true);
        assert drive.text.startsWith("аб!");
        e.navigate(264,false,false);
        assert e.caret==4;
        e.navigate(264,false,false);
        assert e.caret==8;
        e.navigate(263,true,true);
        assert e.selection().equals("cat");
        e.erase(false,false);
        e.insert("🎼");
        e.erase(true,false);
        assert drive.text.endsWith("\n\n");
        e.all();
        e.insert("x".repeat(1023)+"🎼");
        assert drive.text.length()==1023 && e.top>0;
        e.navigate(268,false,true);
        assert e.top==0;
        e.insert("z");
        assert drive.text.length()==1024;
        e.history(false);
        e.insert("y");
        assert !e.canRedo();
        assert drive.put(0,0,"Other",false).isEmpty();
        drive.select(2);
        e.sync(drive);
        assert e.caret==0 && !e.canUndo() && !e.canRedo();
        e.insert("private");
        var viewer=Drive.remote(drive.snapshot(),null);
        e.sync(viewer);
        String before=viewer.text;
        e.all();
        e.insert("blocked");
        assert viewer.text.equals(before) && !e.canUndo();
        System.out.println("Notes editor: wrapping, selection, Unicode, undo, redo, limits and document isolation passed");
    }
}

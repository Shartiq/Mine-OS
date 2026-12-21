package pixelpc.client;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// One instance per desktop. The shell owns tabs, window chrome and keyboard shortcuts.
public interface DesktopApp {
    record Context(Minecraft mc, BlockPos pos, UUID device, UUID account,pixelpc.PhoneModel phone) {
        public Context(Minecraft mc,BlockPos pos,UUID device,UUID account) { this(mc,pos,device,account,null); }
    }

    enum Window {
        COMPACT(87,338), WIDE(62,418), FULL(4,420);
        public final int left, right;
        Window(int left,int right) { this.left=left; this.right=right; }
    }

    String title();
    default String windowTitle() { return title(); }
    default int order() { return 100; }
    default Window window() { return Window.WIDE; }
    default int background() { return 0xffe9ecf3; }
    // Existing baked monitor views only. 0 shows the desktop.
    default int preview() { return 0; }

    // Local coordinates in a 22 x 21 icon.
    void icon(GuiGraphicsExtractor g);
    // Desktop coordinates, as for mouse events. Content starts at (window.left + 2, 21).
    void render(GuiGraphicsExtractor g,int mx,int my);

    default boolean mobile(MobileUI ui) { return false; }
    default boolean mobileBack() { return false; }

    default void onNotice(java.util.function.Consumer<String> send) {}
    default void open() {}
    default void focus(boolean visible) {}
    default void tick(boolean visible) {}
    default void close() {}
    default void dispose() {}
    default void click(double x,double y) {}
    default boolean press(double x,double y,int button) { return false; }
    default void release(double x,double y,int button) {}
    default void move(double x,double y) {}
    default boolean scroll(double x,double y,double delta) { return false; }
    default boolean type(String text) { return false; }
    default boolean key(KeyEvent event) { return false; }
    default boolean keyUp(KeyEvent event) { return false; }
    default void receive(CustomPacketPayload packet) {}
}

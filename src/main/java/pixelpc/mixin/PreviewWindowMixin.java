package pixelpc.mixin;

import com.mojang.blaze3d.systems.GpuBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Preview runs (-Dpixelpc.preview=<folder>) create the game window hidden so screenshots
// can be taken in the background. Normal launches are not affected.
@Mixin(com.mojang.blaze3d.platform.Window.class)
public abstract class PreviewWindowMixin {
    @Inject(method="createGlfwWindow",
        at=@At(value="INVOKE",target="Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"))
    private static void pixelpc$hiddenPreview(int width,int height,String title,long monitor,GpuBackend backend,
                                             CallbackInfoReturnable<Long> info) {
        if (System.getProperty("pixelpc.preview")==null && System.getProperty("pixelpc.testAssembly")==null
                && !Boolean.getBoolean("pixelpc.hidden")) return;
        // GLFW is part of the game at runtime; called reflectively to keep it off the build path.
        try {
            var hint=Class.forName("org.lwjgl.glfw.GLFW").getMethod("glfwWindowHint",int.class,int.class);
            hint.invoke(null,0x00020004,0); // GLFW_VISIBLE = false
            hint.invoke(null,0x0002000C,0); // GLFW_FOCUS_ON_SHOW = false
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot hide preview window",e);
        }
    }
}

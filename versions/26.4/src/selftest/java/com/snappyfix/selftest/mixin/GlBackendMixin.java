package com.snappyfix.selftest.mixin;

import com.mojang.renderpearl.backend.opengl.GlBackend;
import org.lwjgl.sdl.SDLVideo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Headless test machines (Xvfb + Mesa) have no sRGB-capable GLX visual, so the game can't open
 * a window there. Selftest only: drop the sRGB request so the test can run without a GPU.
 */
@Mixin(GlBackend.class)
public abstract class GlBackendMixin {
	@Inject(method = "createWindow", at = @At(value = "INVOKE",
		target = "Lorg/lwjgl/sdl/SDLVideo;SDL_CreateWindow(Ljava/lang/CharSequence;IIJ)J"))
	private void snappyfixSelftest$noSrgb(String title, int width, int height, long flags, CallbackInfoReturnable<Long> cir) {
		SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_FRAMEBUFFER_SRGB_CAPABLE, 0);
	}
}

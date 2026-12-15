package com.snappyfix.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.snappyfix.FrameHooks;
import com.snappyfix.SnappyConfig;
import com.snappyfix.smooth.PreciseFrameLimiter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Measures the frame limiter's wait and, unless turned off, replaces 1.21.11's imprecise
 * glfwWaitEventsTimeout loop with {@link PreciseFrameLimiter}. Input events are still polled
 * every frame by RenderSystem.flipFrame, so nothing is lost by not waiting on them here.
 */
@Mixin(RenderSystem.class)
public abstract class FrameLimiterMixin {
	@Inject(method = "limitDisplayFPS", at = @At("HEAD"), cancellable = true)
	private static void snappyfix$waitStart(int framerateLimit, CallbackInfo ci) {
		FrameHooks.limiterStart();
		if (SnappyConfig.get().preciseFrameLimiter && PreciseFrameLimiter.isHealthy()) {
			PreciseFrameLimiter.waitForNextFrame(framerateLimit);
			FrameHooks.limiterEnd();
			ci.cancel();
		}
	}

	@Inject(method = "limitDisplayFPS", at = @At("RETURN"))
	private static void snappyfix$waitEnd(int framerateLimit, CallbackInfo ci) {
		FrameHooks.limiterEnd();
	}
}

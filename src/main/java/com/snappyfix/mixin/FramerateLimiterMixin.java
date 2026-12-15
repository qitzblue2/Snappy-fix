package com.snappyfix.mixin;

import com.snappyfix.FrameHooks;
import net.minecraft.client.FramerateLimiter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Measures how long each frame spends deliberately waiting in the frame limiter. */
@Mixin(FramerateLimiter.class)
public abstract class FramerateLimiterMixin {
	@Inject(method = "limitDisplayFPS", at = @At("HEAD"))
	private static void snappyfix$waitStart(int framerateLimit, CallbackInfo ci) {
		FrameHooks.limiterStart();
	}

	@Inject(method = "limitDisplayFPS", at = @At("RETURN"))
	private static void snappyfix$waitEnd(int framerateLimit, CallbackInfo ci) {
		FrameHooks.limiterEnd();
	}
}

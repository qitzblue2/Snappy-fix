package com.snappyfix.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.snappyfix.SnappyFixClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the adaptive frame cap lower the FPS limit while you're playing (never raises it). */
@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
	@Shadow
	public abstract FramerateLimitTracker.FramerateThrottleReason getThrottleReason();

	@Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
	private void snappyfix$adaptiveCap(CallbackInfoReturnable<Integer> cir) {
		if (getThrottleReason() == FramerateLimitTracker.FramerateThrottleReason.NONE) {
			int requested = cir.getReturnValueI();
			int capped = SnappyFixClient.adaptiveCap().apply(requested);
			if (capped != requested) {
				cir.setReturnValue(capped);
			}
		}
	}
}

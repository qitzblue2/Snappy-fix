package com.snappyfix.mixin;

import com.snappyfix.FrameHooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the start and end of every frame. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void snappyfix$frameStart(boolean advanceGameTime, CallbackInfo ci) {
		FrameHooks.frameStart((Minecraft) (Object) this);
	}

	@Inject(method = "runTick", at = @At("RETURN"))
	private void snappyfix$frameEnd(boolean advanceGameTime, CallbackInfo ci) {
		FrameHooks.frameEnd();
	}
}

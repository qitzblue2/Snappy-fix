package com.snappyfix.mixin;

import com.snappyfix.SnappyFixClient;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the start and end of every singleplayer (integrated server) tick. */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Unique
	private long snappyfix$tickStart;

	@Inject(method = "tickServer", at = @At("HEAD"))
	private void snappyfix$tickStart(BooleanSupplier haveTime, CallbackInfo ci) {
		snappyfix$tickStart = System.nanoTime();
		SnappyFixClient.watchdog().server.begin();
	}

	@Inject(method = "tickServer", at = @At("RETURN"))
	private void snappyfix$tickEnd(BooleanSupplier haveTime, CallbackInfo ci) {
		SnappyFixClient.watchdog().server.end(System.nanoTime() - snappyfix$tickStart);
	}
}

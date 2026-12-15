package com.snappyfix.compat;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The few calls that differ between Minecraft versions. This is the 1.21.11 version. */
public final class Compat {
	/**
	 * 1.21.11's frame limiter waits with glfwWaitEventsTimeout, which often oversleeps by a
	 * millisecond or more, so frames come out uneven. Snappy Fix swaps in a precise one
	 * (see FrameLimiterMixin), the same approach Mojang later adopted in 26.x.
	 */
	public static final boolean REPLACES_FRAME_LIMITER = true;

	private Compat() {
	}

	public static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
		return ClientCommandManager.literal(name);
	}

	public static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(String name, ArgumentType<T> type) {
		return ClientCommandManager.argument(name, type);
	}

	/** True while a loading overlay (resource reload, startup) covers the screen. */
	public static boolean loadingOverlayShown(Minecraft mc) {
		return mc.getOverlay() != null;
	}

	public static boolean screenOpen(Minecraft mc) {
		return mc.screen != null;
	}

	/** Refresh rate of the monitor the window is on, or 0 if unknown. */
	public static float refreshRate(Minecraft mc) {
		Monitor monitor = mc.getWindow().findBestMonitor();
		return monitor != null && monitor.getCurrentMode() != null ? monitor.getCurrentMode().getRefreshRate() : 0f;
	}

	public static void chat(Minecraft mc, Component message) {
		mc.gui.getChat().addMessage(message);
	}
}

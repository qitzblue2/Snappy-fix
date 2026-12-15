package com.snappyfix.compat;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The few calls that differ between Minecraft versions. This is the 26.4 version. */
public final class Compat {
	/** 26.x already ships a precise sleep-then-spin frame limiter, so there is nothing to replace. */
	public static final boolean REPLACES_FRAME_LIMITER = false;

	private Compat() {
	}

	public static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
		return ClientCommands.literal(name);
	}

	public static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(String name, ArgumentType<T> type) {
		return ClientCommands.argument(name, type);
	}

	/** True while a loading overlay (resource reload, startup) covers the screen. */
	public static boolean loadingOverlayShown(Minecraft mc) {
		return mc.gui.overlay() != null;
	}

	public static boolean screenOpen(Minecraft mc) {
		return mc.gui.screen() != null;
	}

	/** Refresh rate of the monitor the window is on, or 0 if unknown. */
	public static float refreshRate(Minecraft mc) {
		Monitor monitor = mc.getWindow().findBestMonitor();
		return monitor != null && monitor.currentMode() != null ? monitor.currentMode().getRefreshRate() : 0f;
	}

	public static void chat(Minecraft mc, Component message) {
		mc.gui.hud.getChat().addClientSystemMessage(message);
	}
}

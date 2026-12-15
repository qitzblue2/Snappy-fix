package com.snappyfix;

import static com.snappyfix.compat.Compat.argument;
import static com.snappyfix.compat.Compat.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.snappyfix.check.SettingsFixer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/**
 * /snappyfix             - quick status
 * /snappyfix check       - look for problems and get advice
 * /snappyfix fix         - apply the safe fixes
 * /snappyfix blame       - which mods were running during stutters
 * /snappyfix report      - save everything to snappyfix-report.txt
 * /snappyfix adaptive|limiter|alerts|detection on|off, reset
 */
final class SnappyCommands {
	private SnappyCommands() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(literal("snappyfix")
			.executes(ctx -> show(ctx, "Status", Report.status(ctx.getSource().getClient())))
			.then(literal("status").executes(ctx -> show(ctx, "Status", Report.status(ctx.getSource().getClient()))))
			.then(literal("check").executes(ctx -> show(ctx, "Check", Report.check(ctx.getSource().getClient()))))
			.then(literal("blame").executes(ctx -> show(ctx, "Stutter blame", Report.blame(8))))
			.then(literal("fix").executes(SnappyCommands::fix))
			.then(literal("report").executes(SnappyCommands::report))
			.then(literal("reset").executes(ctx -> {
				SnappyFixClient.hitches().clear();
				SnappyFixClient.frames().reset();
				SnappyFixClient.adaptiveCap().reset();
				return say(ctx, ChatFormatting.GREEN, "Cleared all recorded stutters and frame times.");
			}))
			.then(literal("adaptive").then(argument("enabled", BoolArgumentType.bool()).executes(ctx ->
				toggle(ctx, "Adaptive frame cap", v -> SnappyConfig.get().adaptiveFrameCap = v))))
			.then(literal("limiter").then(argument("enabled", BoolArgumentType.bool()).executes(ctx ->
				toggle(ctx, "Precise frame limiter", v -> SnappyConfig.get().preciseFrameLimiter = v))))
			.then(literal("alerts").then(argument("enabled", BoolArgumentType.bool()).executes(ctx ->
				toggle(ctx, "Chat alerts", v -> SnappyConfig.get().chatAlerts = v))))
			.then(literal("detection").then(argument("enabled", BoolArgumentType.bool()).executes(ctx ->
				toggle(ctx, "Stutter detection", v -> SnappyConfig.get().stutterDetection = v)))));
	}

	private static int show(CommandContext<FabricClientCommandSource> ctx, String title, List<Report.Line> lines) {
		FabricClientCommandSource source = ctx.getSource();
		source.sendFeedback(Component.literal("--- Snappy Fix: " + title + " ---").withStyle(ChatFormatting.AQUA));
		for (Report.Line line : lines) {
			source.sendFeedback(Component.literal(line.text()).withStyle(line.color()));
		}
		return 1;
	}

	private static int fix(CommandContext<FabricClientCommandSource> ctx) {
		List<String> changes = SettingsFixer.apply(ctx.getSource().getClient());
		if (changes.isEmpty()) {
			return say(ctx, ChatFormatting.GREEN, "Nothing to fix automatically. Run /snappyfix check for things only you can change (launcher memory, Java flags, mods).");
		}
		say(ctx, ChatFormatting.AQUA, "--- Snappy Fix: applied ---");
		for (String change : changes) {
			say(ctx, ChatFormatting.GREEN, "  " + change);
		}
		return 1;
	}

	private static int report(CommandContext<FabricClientCommandSource> ctx) {
		try {
			Path file = Report.writeFile(ctx.getSource().getClient());
			ctx.getSource().sendFeedback(Component.literal("Saved report: ").withStyle(ChatFormatting.GREEN)
				.append(Component.literal(file.getFileName().toString())
					.withStyle(style -> style.withUnderlined(true).withClickEvent(new ClickEvent.OpenFile(file))))
				.append(Component.literal(" (in your game folder, click to open)").withStyle(ChatFormatting.GRAY)));
			return 1;
		} catch (IOException e) {
			SnappyFixClient.LOGGER.warn("Could not write report", e);
			ctx.getSource().sendError(Component.literal("Could not write the report: " + e.getMessage()));
			return 0;
		}
	}

	private static int toggle(CommandContext<FabricClientCommandSource> ctx, String name, Consumer<Boolean> setter) {
		boolean value = BoolArgumentType.getBool(ctx, "enabled");
		setter.accept(value);
		SnappyConfig.save();
		if (!value && name.startsWith("Adaptive")) {
			SnappyFixClient.adaptiveCap().reset();
		}
		return say(ctx, ChatFormatting.GREEN, name + ": " + (value ? "on" : "off"));
	}

	private static int say(CommandContext<FabricClientCommandSource> ctx, ChatFormatting color, String text) {
		ctx.getSource().sendFeedback(Component.literal(text).withStyle(color));
		return 1;
	}
}

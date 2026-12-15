package com.snappyfix.selftest;

import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.util.FileUtil;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** World creation for the selftest, 26.4 version. */
final class SelfTestCompat {
	private SelfTestCompat() {
	}

	static void createWorld(Minecraft mc, String name) throws IOException {
		LevelSettings settings = new LevelSettings(name, GameType.CREATIVE,
			LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
		String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), name, "");
		mc.createWorldOpenFlows().createFreshLevel(folder, settings, SelectWorldScreen.TEST_OPTIONS,
			WorldPresets::createNormalWorldDimensions, new TitleScreen());
	}
}

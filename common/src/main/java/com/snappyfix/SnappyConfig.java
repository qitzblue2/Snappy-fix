package com.snappyfix;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings stored in config/snappyfix.json. */
public final class SnappyConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("snappyfix.json");

	/** Caps FPS at a rate your PC can hold steadily, so frame times stay even instead of jumping around. */
	public boolean adaptiveFrameCap = true;
	/**
	 * Uses a precise sleep-then-spin frame limiter on Minecraft versions whose own limiter
	 * oversleeps (1.21.x). Has no effect on 26.x, which already has one.
	 */
	public boolean preciseFrameLimiter = true;
	/** Lowest FPS the adaptive cap will ever pick. */
	public int adaptiveMinFps = 40;
	/** Watches for stutters and records which mod (or part of the game) was running when they happened. */
	public boolean stutterDetection = true;
	/** Posts a short chat message when one mod keeps causing stutters. */
	public boolean chatAlerts = true;
	/** A frame counts as a stutter when it takes this many times longer than a normal frame. */
	public double stutterMultiplier = 2.5;
	/** ...and is at least this long, in milliseconds. */
	public int stutterMinMs = 33;

	private static SnappyConfig instance = new SnappyConfig();

	public static SnappyConfig get() {
		return instance;
	}

	public static void load() {
		if (Files.exists(FILE)) {
			try (Reader reader = Files.newBufferedReader(FILE)) {
				SnappyConfig loaded = GSON.fromJson(reader, SnappyConfig.class);
				if (loaded != null) {
					instance = loaded;
				}
			} catch (IOException | RuntimeException e) {
				SnappyFixClient.LOGGER.warn("Could not read {}, using defaults", FILE, e);
			}
		}
		instance.clamp();
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(instance, writer);
			}
		} catch (IOException e) {
			SnappyFixClient.LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	private void clamp() {
		adaptiveMinFps = Math.clamp(adaptiveMinFps, 20, 240);
		stutterMultiplier = Math.clamp(stutterMultiplier, 1.5, 10.0);
		stutterMinMs = Math.clamp(stutterMinMs, 16, 1000);
	}
}

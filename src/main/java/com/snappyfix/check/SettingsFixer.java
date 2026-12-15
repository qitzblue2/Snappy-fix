package com.snappyfix.check;

import com.snappyfix.SnappyConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.PrioritizeChunkUpdates;

/** Applies the safe fixes from {@link EnvironmentCheck}. Never touches anything you'd notice visually. */
public final class SettingsFixer {
	private SettingsFixer() {
	}

	/** @return a description of each change made (empty if nothing needed changing) */
	public static List<String> apply(Minecraft mc) {
		List<String> changes = new ArrayList<>();
		Options o = mc.options;
		SnappyConfig config = SnappyConfig.get();

		if (!config.adaptiveFrameCap && !o.enableVsync().get()) {
			config.adaptiveFrameCap = true;
			SnappyConfig.save();
			changes.add("Turned on the adaptive frame cap (keeps frame times even)");
		}
		if (o.prioritizeChunkUpdates().get() == PrioritizeChunkUpdates.NEARBY) {
			o.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.NONE);
			changes.add("Chunk Builder: Fully Blocking -> Threaded");
		}
		int sim = o.simulationDistance().get();
		if (sim > 10) {
			o.simulationDistance().set(8);
			changes.add("Simulation distance: " + sim + " -> 8");
		}
		if (!changes.isEmpty()) {
			o.save();
		}
		return changes;
	}
}

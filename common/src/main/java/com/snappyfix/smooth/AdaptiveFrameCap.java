package com.snappyfix.smooth;

import com.snappyfix.compat.Compat;
import com.snappyfix.SnappyConfig;
import com.snappyfix.diag.FrameStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * Picks a frame cap your PC can hold steadily.
 *
 * <p>Uneven frame times feel worse than a slightly lower but steady frame rate: 90, 140, 70, 160
 * FPS looks jerky, while a flat 90 looks smooth. This looks at how long recent frames took to
 * work on (the 90th percentile, so rare spikes don't count), and caps the frame rate just below
 * what the PC can sustain. When possible it uses an even fraction of the monitor's refresh rate
 * (for example 72 on a 144 Hz screen) so every frame stays on screen for the same time.
 *
 * <p>It only ever lowers the cap you set, never raises it, and it stays out of the way when
 * VSync is on, because VSync already paces frames.
 *
 * <p>It also never caps below {@link #FLOOR_OF_TYPICAL} of what a typical (median) frame
 * allows. In a spiky modpack, where more than one frame in ten is slow, aiming at the slow
 * frames would throw away most of your FPS for a small gain in steadiness; the floor keeps it
 * to a light trim instead.
 */
public final class AdaptiveFrameCap {
	private static final int WINDOW = 180;
	private static final int EVALUATE_EVERY = 60;
	private static final int RAISE_AFTER = 3;
	private static final double HEADROOM = 1.12;
	private static final double FLOOR_OF_TYPICAL = 0.8;

	private final FrameStats frames;
	private int cap = Options.UNLIMITED_FRAMERATE_CUTOFF;
	private int raiseVotes;
	private long lastEvaluatedFrame;
	private float refreshRate = 60f;
	private long refreshCheckedAt;
	private double typicalFps;
	private double steadyFps;

	public AdaptiveFrameCap(FrameStats frames) {
		this.frames = frames;
	}

	/** Called with the cap Minecraft wants to use; returns the cap to actually use. */
	public int apply(int requested) {
		SnappyConfig config = SnappyConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!config.adaptiveFrameCap || mc.options.enableVsync().get() || mc.level == null) {
			cap = Options.UNLIMITED_FRAMERATE_CUTOFF;
			return requested;
		}
		long total = frames.totalFrames();
		if (total - lastEvaluatedFrame >= EVALUATE_EVERY && frames.count() >= WINDOW) {
			lastEvaluatedFrame = total;
			evaluate(mc, config);
		}
		return Math.min(requested, cap);
	}

	private void evaluate(Minecraft mc, SnappyConfig config) {
		long p50 = frames.workPercentile(WINDOW, 0.50);
		long p90 = frames.workPercentile(WINDOW, 0.90);
		if (p50 <= 0 || p90 <= 0) {
			return;
		}
		typicalFps = 1e9 / p50;
		steadyFps = 1e9 / (p90 * HEADROOM);
		int target = pick(steadyFps, refreshRate(mc), config.adaptiveMinFps);
		int floor = (int) (Math.floor(typicalFps * FLOOR_OF_TYPICAL / 5) * 5);
		target = Math.min(Options.UNLIMITED_FRAMERATE_CUTOFF, Math.max(target, floor));
		if (target < cap) {
			// Getting worse: lower straight away.
			cap = target;
			raiseVotes = 0;
		} else if (target > cap) {
			// Getting better: only raise once it has been better for a few seconds, to avoid see-sawing.
			if (++raiseVotes >= RAISE_AFTER) {
				cap = target;
				raiseVotes = 0;
			}
		} else {
			raiseVotes = 0;
		}
	}

	static int pick(double sustainable, float refresh, int minFps) {
		if (sustainable >= Options.UNLIMITED_FRAMERATE_CUTOFF) {
			return Options.UNLIMITED_FRAMERATE_CUTOFF;
		}
		int result;
		int divisor = refresh > 0 ? (int) Math.ceil(refresh / sustainable) : 0;
		double even = divisor > 0 ? refresh / divisor : 0;
		if (even >= sustainable * 0.85) {
			result = (int) Math.floor(even);
		} else {
			result = (int) (Math.floor(sustainable / 5) * 5);
		}
		return Math.clamp(result, minFps, Options.UNLIMITED_FRAMERATE_CUTOFF);
	}

	private float refreshRate(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (now - refreshCheckedAt > 5000) {
			refreshCheckedAt = now;
			refreshRate = Compat.refreshRate(mc);
		}
		return refreshRate;
	}

	/** The cap currently chosen, or 260 when it isn't limiting anything. */
	public int currentCap() {
		return cap;
	}

	/** FPS a typical (median) frame would allow, from the last evaluation. */
	public double typicalFps() {
		return typicalFps;
	}

	/** FPS the slowest 10% of frames would allow, from the last evaluation. */
	public double steadyFps() {
		return steadyFps;
	}

	public float monitorRefreshRate() {
		return refreshRate;
	}

	public void reset() {
		cap = Options.UNLIMITED_FRAMERATE_CUTOFF;
		raiseVotes = 0;
	}
}

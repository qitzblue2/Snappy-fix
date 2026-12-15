package com.snappyfix.diag;

import java.util.Arrays;

/**
 * Rolling frame-time history. Only the render thread writes to it; the render thread
 * also reads it (commands and the HUD run there), so no locking is needed except for
 * the median, which the watchdog thread reads through a volatile field.
 */
public final class FrameStats {
	private static final int SIZE = 1024;

	/** Time from one frame to the next, i.e. what you actually see on screen. */
	private final long[] frameNs = new long[SIZE];
	/** Time spent working on a frame, not counting the frame limiter's wait. */
	private final long[] workNs = new long[SIZE];
	private int index;
	private int count;
	private long totalFrames;
	private volatile long medianFrameNs = 16_000_000L;

	public void record(long frameDurationNs, long workDurationNs) {
		frameNs[index] = frameDurationNs;
		workNs[index] = workDurationNs;
		index = (index + 1) % SIZE;
		if (count < SIZE) {
			count++;
		}
		totalFrames++;
		if ((totalFrames & 15) == 0) {
			medianFrameNs = percentile(frameNs, 128, 0.5);
		}
	}

	public long medianFrameNs() {
		return medianFrameNs;
	}

	/** Percentile (0..1) of the most recent {@code window} frame times. */
	public long framePercentile(int window, double p) {
		return percentile(frameNs, window, p);
	}

	/** Percentile (0..1) of the most recent {@code window} work times. */
	public long workPercentile(int window, double p) {
		return percentile(workNs, window, p);
	}

	public int count() {
		return count;
	}

	public long totalFrames() {
		return totalFrames;
	}

	/** Average FPS over the stored history. */
	public double averageFps() {
		if (count == 0) {
			return 0;
		}
		long sum = 0;
		for (int i = 0; i < count; i++) {
			sum += frameNs[i];
		}
		return sum == 0 ? 0 : count * 1e9 / sum;
	}

	/** "1% low" FPS: the frame rate of the slowest 1% of frames. */
	public double onePercentLowFps() {
		long p99 = framePercentile(count, 0.99);
		return p99 == 0 ? 0 : 1e9 / p99;
	}

	/**
	 * How uneven frame pacing is: the average jump between one frame's time and the next,
	 * as a fraction of the median frame. 0 is perfectly even; above ~0.25 starts to feel jittery.
	 */
	public double jitter() {
		if (count < 3) {
			return 0;
		}
		long median = Math.max(1, framePercentile(count, 0.5));
		double sum = 0;
		int newest = Math.floorMod(index - 1, SIZE);
		for (int i = 1; i < count; i++) {
			long a = frameNs[Math.floorMod(newest - i + 1, SIZE)];
			long b = frameNs[Math.floorMod(newest - i, SIZE)];
			sum += Math.abs(a - b);
		}
		return sum / (count - 1) / median;
	}

	public void reset() {
		Arrays.fill(frameNs, 0);
		Arrays.fill(workNs, 0);
		index = 0;
		count = 0;
	}

	private long percentile(long[] source, int window, double p) {
		int n = Math.min(window, count);
		if (n == 0) {
			return 0;
		}
		long[] copy = new long[n];
		for (int i = 0; i < n; i++) {
			copy[i] = source[Math.floorMod(index - 1 - i, SIZE)];
		}
		Arrays.sort(copy);
		return copy[Math.min(n - 1, (int) Math.floor(p * (n - 1) + 0.5))];
	}
}

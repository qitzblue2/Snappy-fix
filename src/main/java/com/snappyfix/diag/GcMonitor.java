package com.snappyfix.diag;

import com.snappyfix.SnappyFixClient;
import com.sun.management.GarbageCollectionNotificationInfo;
import com.sun.management.GcInfo;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;

/**
 * Records Java garbage-collection pauses. During a pause the whole game freezes, which looks
 * exactly like a stutter, so hitches that line up with a pause are blamed on memory, not on a mod.
 */
public final class GcMonitor {
	private static final int SIZE = 256;

	/** Start and end of each pause, in milliseconds since the JVM started. */
	private final long[] starts = new long[SIZE];
	private final long[] ends = new long[SIZE];
	private int index;
	private int count;
	private long pauseCount;
	private long pauseTotalMs;
	private long longPauseCount;
	private long worstPauseMs;
	private final List<String> collectorNames = new ArrayList<>();

	public void install() {
		for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
			collectorNames.add(bean.getName());
			if (bean instanceof NotificationEmitter emitter) {
				emitter.addNotificationListener((notification, handback) -> {
					if (GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(notification.getType())) {
						GarbageCollectionNotificationInfo info =
							GarbageCollectionNotificationInfo.from((CompositeData) notification.getUserData());
						onCollection(info);
					}
				}, null, null);
			}
		}
		SnappyFixClient.LOGGER.info("Garbage collectors: {}", collectorNames);
	}

	private void onCollection(GarbageCollectionNotificationInfo info) {
		// Concurrent collectors (ZGC/Shenandoah cycles, G1's concurrent marking) run alongside the
		// game and don't freeze it, so only real pauses count.
		String name = info.getGcName();
		if (name.contains("Cycles") || name.contains("Concurrent")) {
			return;
		}
		GcInfo gc = info.getGcInfo();
		long duration = gc.getDuration();
		synchronized (this) {
			starts[index] = gc.getStartTime();
			ends[index] = gc.getEndTime();
			index = (index + 1) % SIZE;
			if (count < SIZE) {
				count++;
			}
			pauseCount++;
			pauseTotalMs += duration;
			worstPauseMs = Math.max(worstPauseMs, duration);
			if (duration >= 50) {
				longPauseCount++;
			}
		}
	}

	/** How many milliseconds of GC pause fall inside the given window (JVM-uptime milliseconds). */
	public synchronized long pauseOverlapMs(long fromMs, long toMs) {
		long overlap = 0;
		for (int i = 0; i < count; i++) {
			long s = Math.max(starts[i], fromMs);
			long e = Math.min(ends[i], toMs);
			if (e > s) {
				overlap += e - s;
			}
		}
		return overlap;
	}

	public synchronized long pauseCount() {
		return pauseCount;
	}

	public synchronized long pauseTotalMs() {
		return pauseTotalMs;
	}

	public synchronized long longPauseCount() {
		return longPauseCount;
	}

	public synchronized long worstPauseMs() {
		return worstPauseMs;
	}

	public List<String> collectorNames() {
		return collectorNames;
	}

	public boolean usingZgc() {
		return collectorNames.stream().anyMatch(n -> n.startsWith("ZGC"));
	}

	public boolean usingShenandoah() {
		return collectorNames.stream().anyMatch(n -> n.startsWith("Shenandoah"));
	}
}

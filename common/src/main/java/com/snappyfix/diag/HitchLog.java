package com.snappyfix.diag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Everything the watchdog has found this session. Written by the watchdog, read by the render thread. */
public final class HitchLog {
	public static final String GC = "Java garbage collection (memory)";
	private static final int KEEP = 300;

	private final Deque<Hitch> recent = new ArrayDeque<>();
	private final Map<String, Totals> totals = new HashMap<>();
	private long frameHitches;
	private long serverHitches;

	public static final class Totals {
		public final String culprit;
		public long frameHitches;
		public long serverHitches;
		public long ms;

		Totals(String culprit) {
			this.culprit = culprit;
		}

		public long hitches() {
			return frameHitches + serverHitches;
		}
	}

	public synchronized void add(Hitch hitch) {
		recent.addLast(hitch);
		while (recent.size() > KEEP) {
			recent.removeFirst();
		}
		if (hitch.kind() == Hitch.Kind.FRAME) {
			frameHitches++;
		} else {
			serverHitches++;
		}
		Totals main = totals.computeIfAbsent(hitch.culprit(), Totals::new);
		if (hitch.kind() == Hitch.Kind.FRAME) {
			main.frameHitches++;
		} else {
			main.serverHitches++;
		}
		for (Map.Entry<String, Long> e : hitch.shares().entrySet()) {
			totals.computeIfAbsent(e.getKey(), Totals::new).ms += e.getValue();
		}
	}

	/** Culprits sorted by how much stutter time they caused. */
	public synchronized List<Totals> ranking() {
		List<Totals> list = new ArrayList<>(totals.values());
		list.sort(Comparator.comparingLong((Totals t) -> t.ms).reversed());
		return list;
	}

	public synchronized List<Hitch> recent(int max) {
		List<Hitch> list = new ArrayList<>(recent);
		return list.subList(Math.max(0, list.size() - max), list.size());
	}

	/** Hitches of the given kind in the last {@code windowMs} milliseconds. */
	public synchronized List<Hitch> since(Hitch.Kind kind, long windowMs) {
		long cutoff = System.currentTimeMillis() - windowMs;
		List<Hitch> list = new ArrayList<>();
		for (Hitch h : recent) {
			if (h.kind() == kind && h.timeMs() >= cutoff) {
				list.add(h);
			}
		}
		return list;
	}

	public synchronized long frameHitches() {
		return frameHitches;
	}

	public synchronized long serverHitches() {
		return serverHitches;
	}

	public synchronized void clear() {
		recent.clear();
		totals.clear();
		frameHitches = 0;
		serverHitches = 0;
	}
}

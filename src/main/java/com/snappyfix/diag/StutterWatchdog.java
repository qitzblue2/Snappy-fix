package com.snappyfix.diag;

import com.snappyfix.SnappyConfig;
import com.snappyfix.SnappyFixClient;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A background thread that notices when the render thread (one frame) or the integrated server
 * thread (one tick) has been busy for too long. While it is stuck, the watchdog takes stack
 * samples and works out whose code is running, so a stutter can be traced back to a mod.
 */
public final class StutterWatchdog {
	private static final long POLL_MS = 4;
	private static final long SAMPLE_INTERVAL_NS = 8_000_000L;
	private static final int MAX_SAMPLES = 120;
	/** Wait this long before finalising a hitch, so the GC notification for it has arrived. */
	private static final long SETTLE_NS = 500_000_000L;
	private static final long SERVER_THRESHOLD_NS = 75_000_000L;
	private static final int WARMUP_FRAMES = 64;

	private final ModIndex mods;
	private final GcMonitor gc;
	private final FrameStats frames;
	private final HitchLog log;
	private final long jvmStartNanos;

	public final Watch render = new Watch(Hitch.Kind.FRAME);
	public final Watch server = new Watch(Hitch.Kind.SERVER_TICK);
	private final ConcurrentLinkedQueue<Pending> pending = new ConcurrentLinkedQueue<>();

	public StutterWatchdog(ModIndex mods, GcMonitor gc, FrameStats frames, HitchLog log) {
		this.mods = mods;
		this.gc = gc;
		this.frames = frames;
		this.log = log;
		this.jvmStartNanos = System.nanoTime() - ManagementFactory.getRuntimeMXBean().getUptime() * 1_000_000L;
	}

	public void start() {
		Thread thread = new Thread(this::loop, "SnappyFix watchdog");
		thread.setDaemon(true);
		thread.setPriority(Thread.MAX_PRIORITY);
		thread.start();
	}

	long thresholdNs(Hitch.Kind kind) {
		if (kind == Hitch.Kind.SERVER_TICK) {
			return SERVER_THRESHOLD_NS;
		}
		if (frames.count() < WARMUP_FRAMES) {
			// Don't judge frames until we know what a normal frame looks like.
			return Long.MAX_VALUE / 4;
		}
		SnappyConfig config = SnappyConfig.get();
		long byMedian = (long) (frames.medianFrameNs() * config.stutterMultiplier);
		return Math.max(config.stutterMinMs * 1_000_000L, byMedian);
	}

	private void loop() {
		while (true) {
			try {
				Thread.sleep(POLL_MS);
				if (SnappyConfig.get().stutterDetection) {
					long now = System.nanoTime();
					render.maybeSample(now);
					server.maybeSample(now);
					settle(now);
				}
			} catch (InterruptedException e) {
				return;
			} catch (Throwable t) {
				SnappyFixClient.LOGGER.warn("Watchdog error", t);
			}
		}
	}

	private void settle(long now) {
		Pending p;
		while ((p = pending.peek()) != null && now - p.endNs >= SETTLE_NS) {
			pending.poll();
			log.add(finish(p));
		}
	}

	private Hitch finish(Pending p) {
		long durationMs = Math.max(1, (p.endNs - p.startNs) / 1_000_000L);
		long gcMs = Math.min(durationMs, gc.pauseOverlapMs(uptimeMs(p.startNs), uptimeMs(p.endNs) + 1));
		Map<String, Long> shares = new HashMap<>();
		if (gcMs > 0) {
			shares.put(HitchLog.GC, gcMs);
		}
		long rest = durationMs - gcMs;
		int total = p.counts.values().stream().mapToInt(Integer::intValue).sum();
		if (total > 0 && rest > 0) {
			for (Map.Entry<String, Integer> e : p.counts.entrySet()) {
				shares.merge(e.getKey(), rest * e.getValue() / total, Long::sum);
			}
		} else if (rest > 0) {
			// Too short to catch a sample: we only know it was slow.
			shares.merge("Unknown (too short to sample)", rest, Long::sum);
		}
		String culprit = shares.entrySet().stream()
			.max(Map.Entry.comparingByValue())
			.map(Map.Entry::getKey)
			.orElse("Unknown");
		return new Hitch(p.kind, System.currentTimeMillis() - (System.nanoTime() - p.endNs) / 1_000_000L,
			durationMs, gcMs, culprit, shares);
	}

	private long uptimeMs(long nanos) {
		return (nanos - jvmStartNanos) / 1_000_000L;
	}

	/** Turns one stack sample into a readable culprit. */
	String blame(StackTraceElement[] stack, Hitch.Kind kind) {
		boolean inDriver = false;
		for (int i = 0; i < stack.length; i++) {
			StackTraceElement frame = stack[i];
			String cls = frame.getClassName();
			String mod = mods.modFor(frame);
			if (mod != null) {
				return mod;
			}
			if (cls.startsWith("org.lwjgl") || frame.isNativeMethod()) {
				inDriver = true;
				continue;
			}
			if (cls.startsWith("java.") || cls.startsWith("jdk.") || cls.startsWith("sun.")
				|| cls.startsWith("com.google.") || cls.startsWith("it.unimi.") || cls.startsWith("org.apache.")) {
				continue;
			}
			if (cls.startsWith("net.minecraft.") || cls.startsWith("com.mojang.")) {
				String area = vanillaArea(cls, inDriver, kind);
				String via = callingMod(stack, i + 1);
				return via == null ? area : area + " (called by " + via + ")";
			}
		}
		return inDriver ? "Graphics driver / GPU" : "Java / JVM";
	}

	private String callingMod(StackTraceElement[] stack, int from) {
		for (int i = from; i < Math.min(stack.length, from + 12); i++) {
			String mod = mods.modFor(stack[i]);
			// Fabric API hooks sit under nearly everything, so naming them adds noise, not insight.
			if (mod != null && !mod.startsWith("Fabric ")) {
				return mod;
			}
		}
		return null;
	}

	private static String vanillaArea(String cls, boolean inDriver, Hitch.Kind kind) {
		String lower = cls.toLowerCase();
		String simple = cls.substring(cls.lastIndexOf('.') + 1);
		int inner = simple.indexOf('$');
		if (inner > 0) {
			simple = simple.substring(0, inner);
		}
		if (lower.startsWith("com.mojang.renderpearl") || lower.startsWith("com.mojang.blaze3d")) {
			// Minecraft's thin layer over OpenGL/Vulkan: time here is the graphics driver or GPU working.
			return inDriver ? "Graphics driver / GPU (called from Minecraft)" : "Minecraft: sending work to the GPU";
		}
		if (lower.contains("chunk") || lower.contains("section")) {
			return kind == Hitch.Kind.SERVER_TICK ? "Minecraft: chunk loading/generation" : "Minecraft: chunk building";
		}
		if (lower.contains("reload") || lower.contains("resource") || lower.contains("texture") || lower.contains("shader")) {
			return "Minecraft: loading resources/shaders";
		}
		if (lower.contains(".entity.") || lower.contains("entityrender")) {
			return "Minecraft: entities";
		}
		if (lower.contains("levelrenderer") || lower.contains("gamerenderer")) {
			return "Minecraft: world rendering";
		}
		if (lower.contains(".gui.")) {
			return "Minecraft: menus/HUD";
		}
		if (lower.contains("storage") || lower.contains("regionfile") || lower.contains(".nbt.")) {
			return "Minecraft: saving/loading the world";
		}
		return "Minecraft: " + simple;
	}

	private record Pending(Hitch.Kind kind, long startNs, long endNs, Map<String, Integer> counts) {
	}

	/** Tracks one thread. The watched thread calls begin()/end(); the watchdog calls maybeSample(). */
	public final class Watch {
		private final Hitch.Kind kind;
		private volatile Thread thread;
		private volatile long startNs;
		private volatile boolean waiting;
		private final Map<String, Integer> counts = new HashMap<>();
		private long lastSampleNs;
		private int samples;

		Watch(Hitch.Kind kind) {
			this.kind = kind;
		}

		public void begin() {
			Thread current = Thread.currentThread();
			if (thread != current) {
				thread = current;
			}
			waiting = false;
			startNs = System.nanoTime();
		}

		/** The frame is now just waiting (frame limiter), so don't count it as stuck. */
		public void setWaiting(boolean waiting) {
			this.waiting = waiting;
		}

		/** @param busyNs how long the thread was actually working (excluding deliberate waiting) */
		public void end(long busyNs) {
			long start = startNs;
			if (start == 0) {
				return;
			}
			long end = System.nanoTime();
			startNs = 0;
			waiting = false;
			boolean slow = busyNs > thresholdNs(kind);
			synchronized (this) {
				if ((slow || samples > 0) && SnappyConfig.get().stutterDetection) {
					pending.add(new Pending(kind, start, end, new HashMap<>(counts)));
				}
				counts.clear();
				samples = 0;
			}
		}

		/** Ends the current frame/tick without recording it (used for loading screens). */
		public void cancel() {
			startNs = 0;
			waiting = false;
			synchronized (this) {
				counts.clear();
				samples = 0;
			}
		}

		void maybeSample(long now) {
			long start = startNs;
			Thread t = thread;
			if (start == 0 || t == null || waiting || now - start < thresholdNs(kind)) {
				return;
			}
			if (now - lastSampleNs < SAMPLE_INTERVAL_NS) {
				return;
			}
			lastSampleNs = now;
			StackTraceElement[] stack = t.getStackTrace();
			String who = blame(stack, kind);
			synchronized (this) {
				// The frame may have finished while we were sampling; drop the sample if so.
				if (startNs == start && samples < MAX_SAMPLES) {
					counts.merge(who, 1, Integer::sum);
					samples++;
				}
			}
		}
	}
}

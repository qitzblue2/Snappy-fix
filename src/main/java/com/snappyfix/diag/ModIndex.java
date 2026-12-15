package com.snappyfix.diag;

import com.snappyfix.SnappyFixClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * Works out which mod a line of a stack trace belongs to. It uses two clues:
 * <ul>
 *   <li>the Java package of the class, matched against the packages inside each mod's jar;</li>
 *   <li>the name of mixin-injected methods, which Fabric tags with the mod id
 *       (for example {@code handler$zfo000$iris$beginRender}).</li>
 * </ul>
 */
public final class ModIndex {
	/** Mods that are part of the game or the platform itself, never blamed. */
	private static final Set<String> PLATFORM = Set.of("minecraft", "java", "fabricloader", "mixinextras", "snappyfix");
	private static final Pattern MIXIN_METHOD = Pattern.compile("^[a-zA-Z]+\\$[a-z]{3}\\d{3}\\$([a-z0-9_\\-]+)\\$");

	private final Map<String, String> packageToMod = new ConcurrentHashMap<>();
	private final Map<String, String> classCache = new ConcurrentHashMap<>();
	private volatile boolean ready;

	/** Scans the installed mods on a background thread. */
	public void buildAsync() {
		Thread thread = new Thread(this::build, "SnappyFix mod index");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		thread.start();
	}

	private void build() {
		long start = System.nanoTime();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			String id = mod.getMetadata().getId();
			if (PLATFORM.contains(id)) {
				continue;
			}
			String label = displayName(mod);
			for (Path root : mod.getRootPaths()) {
				try (Stream<Path> files = Files.walk(root, 12)) {
					files.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
						Path parent = root.relativize(p).getParent();
						if (parent != null) {
							String pkg = parent.toString().replace('/', '.').replace('\\', '.');
							if (!pkg.startsWith("net.minecraft") && !pkg.startsWith("com.mojang")) {
								packageToMod.putIfAbsent(pkg, label);
							}
						}
					});
				} catch (IOException | RuntimeException e) {
					SnappyFixClient.LOGGER.debug("Could not index {}", id, e);
				}
			}
		}
		ready = true;
		SnappyFixClient.LOGGER.info("Indexed {} packages from installed mods in {} ms",
			packageToMod.size(), (System.nanoTime() - start) / 1_000_000);
	}

	public boolean isReady() {
		return ready;
	}

	/** Returns the display name of the mod a stack frame belongs to, or null for game/Java code. */
	public String modFor(StackTraceElement frame) {
		Matcher m = MIXIN_METHOD.matcher(frame.getMethodName());
		if (m.find()) {
			String id = m.group(1);
			if (!PLATFORM.contains(id)) {
				Optional<ModContainer> mod = FabricLoader.getInstance().getModContainer(id);
				return mod.map(ModIndex::displayName).orElse(id);
			}
		}
		if (!ready) {
			return null;
		}
		String className = frame.getClassName();
		String cached = classCache.get(className);
		if (cached != null) {
			return cached.isEmpty() ? null : cached;
		}
		String found = lookupPackage(className);
		classCache.put(className, found == null ? "" : found);
		return found;
	}

	private String lookupPackage(String className) {
		int dot = className.lastIndexOf('.');
		String pkg = dot < 0 ? "" : className.substring(0, dot);
		// Stop at two segments ("com.example") so one mod can't claim a whole top-level namespace.
		while (pkg.indexOf('.') > 0) {
			String mod = packageToMod.get(pkg);
			if (mod != null) {
				return mod;
			}
			int cut = pkg.lastIndexOf('.');
			pkg = cut < 0 ? "" : pkg.substring(0, cut);
		}
		return null;
	}

	/** Uses the parent mod's name for bundled sub-mods, so all Fabric API modules show as "Fabric API". */
	private static String displayName(ModContainer mod) {
		ModContainer top = mod;
		while (top.getContainingMod().isPresent()) {
			top = top.getContainingMod().get();
		}
		return top.getMetadata().getName();
	}
}

package com.snappyfix.diag;

import com.snappyfix.SnappyFixClient;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Names the part of Minecraft a class belongs to (chunks, entities, rendering...).
 *
 * <p>On versions with readable class names this applies {@code areas.rules} directly. On
 * obfuscated versions (classes are called {@code net.minecraft.class_1234}) it uses a table
 * made at build time from the same rules, so the report reads the same on every version.
 */
public final class VanillaAreas {
	private static final Pattern OBFUSCATED = Pattern.compile("net\\.minecraft\\.class_\\d+.*");

	private final List<String[]> rules = new ArrayList<>();
	private final Map<String, String> obfuscatedTable = new HashMap<>();
	private final Map<String, String> cache = new ConcurrentHashMap<>();

	public VanillaAreas() {
		readLines("/snappyfix/areas.rules", line -> {
			int bar = line.indexOf('|');
			if (bar > 0) {
				rules.add(new String[] {line.substring(0, bar).trim(), line.substring(bar + 1).trim()});
			}
		});
		List<String> labels = new ArrayList<>();
		readLines("/snappyfix/areas-intermediary.txt", line -> {
			if (line.startsWith("=")) {
				labels.add(line.substring(1));
			} else {
				int space = line.indexOf(' ');
				if (space > 0) {
					obfuscatedTable.put("net.minecraft." + line.substring(0, space), labels.get(Integer.parseInt(line.substring(space + 1))));
				}
			}
		});
	}

	/** The area for a Minecraft class, or null if it isn't one of the known areas. */
	public String areaOf(String className) {
		return cache.computeIfAbsent(className, this::compute).transform(a -> a.isEmpty() ? null : a);
	}

	private String compute(String className) {
		if (OBFUSCATED.matcher(className).matches()) {
			int inner = className.indexOf('$');
			String outer = inner > 0 ? className.substring(0, inner) : className;
			return obfuscatedTable.getOrDefault(outer, "");
		}
		String lower = className.toLowerCase(Locale.ROOT);
		for (String[] rule : rules) {
			if (lower.contains(rule[0])) {
				return rule[1];
			}
		}
		return "";
	}

	public static boolean isObfuscated(String className) {
		return OBFUSCATED.matcher(className).matches();
	}

	private interface LineHandler {
		void accept(String line);
	}

	private static void readLines(String resource, LineHandler handler) {
		try (InputStream in = VanillaAreas.class.getResourceAsStream(resource)) {
			if (in == null) {
				return;
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			while ((line = reader.readLine()) != null) {
				line = line.strip();
				if (!line.isEmpty() && !line.startsWith("#")) {
					handler.accept(line);
				}
			}
		} catch (IOException | RuntimeException e) {
			SnappyFixClient.LOGGER.warn("Could not read {}", resource, e);
		}
	}
}

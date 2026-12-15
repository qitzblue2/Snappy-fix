package com.snappyfix.diag;

import java.util.Map;

/**
 * One stutter: a frame or a server tick that took much longer than normal.
 *
 * @param kind      whether it was a rendered frame or an integrated-server tick
 * @param timeMs    when it ended, as System.currentTimeMillis()
 * @param durationMs how long it took
 * @param gcMs      how much of it was a Java garbage-collection pause
 * @param culprit   who was running most of the time (a mod name, a part of Minecraft, or GC)
 * @param shares    milliseconds attributed to each culprit
 */
public record Hitch(Kind kind, long timeMs, long durationMs, long gcMs, String culprit, Map<String, Long> shares) {
	public enum Kind {
		FRAME("frame"),
		SERVER_TICK("server tick");

		public final String label;

		Kind(String label) {
			this.label = label;
		}
	}
}

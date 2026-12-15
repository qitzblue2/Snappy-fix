package com.snappyfix.check;

/**
 * One thing the checker noticed.
 *
 * @param severity how much it is likely to matter
 * @param title    a short summary
 * @param advice   what to do about it
 * @param autoFix  true if {@code /snappyfix fix} can change it for you
 */
public record Finding(Severity severity, String title, String advice, boolean autoFix) {
	public enum Severity {
		PROBLEM("!!"),
		WARNING("!"),
		TIP("i"),
		OK("ok");

		public final String icon;

		Severity(String icon) {
			this.icon = icon;
		}
	}
}

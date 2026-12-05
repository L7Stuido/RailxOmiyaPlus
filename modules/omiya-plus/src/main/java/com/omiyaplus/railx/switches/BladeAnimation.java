package com.omiyaplus.railx.switches;

/** Interpolation on a caller-supplied local timeline. A reversal starts at the current pose. */
public final class BladeAnimation {
	private double from, target, started, duration;
	public BladeAnimation(double initial) { from = target = initial; }
	public double value(double time) {
		return from + (target - from) * smooth(duration <= 0 ? 1 : (time - started) / duration);
	}
	public double changedAt() { return started; }
	public void target(double next, double time, double ticks) {
		if (next == target) return;
		from = value(time);
		target = next;
		started = time;
		duration = ticks;
	}
	public static double smooth(double t) {
		t = Math.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}
	public static double envelope(double distance, double length) {
		return 1 - smooth(distance / length);
	}
}

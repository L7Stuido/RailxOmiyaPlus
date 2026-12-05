package com.omiyaplus.railx.switches;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BladeAnimationTest {
	@Test void initialStateDoesNotAnimate() {
		var animation = new BladeAnimation(1);
		assertEquals(1, animation.value(0));
		assertEquals(1, animation.value(10000));
	}
	@Test void reversalStartsAtCurrentPoseAndFinishesExactly() {
		var animation = new BladeAnimation(0);
		animation.target(1, 100, 8);
		double halfway = animation.value(104);
		assertEquals(0.5, halfway, 1e-12);
		animation.target(0, 104, 8);
		assertEquals(halfway, animation.value(104), 1e-12);
		assertEquals(0.25, animation.value(108), 1e-12);
		assertEquals(0, animation.value(112));
		assertEquals(0, animation.value(1000));
	}
	@Test void repeatedNetworkStateDoesNotRestartTheTransition() {
		var animation = new BladeAnimation(0);
		animation.target(1, 0, 8);
		animation.target(1, 4, 8);
		assertEquals(1, animation.value(8));
	}
	@Test void instantModeAndFixedHeel() {
		var animation = new BladeAnimation(0);
		animation.target(1, 10, 0);
		assertEquals(1, animation.value(10));
		assertEquals(1, BladeAnimation.envelope(0, 4));
		assertEquals(0, BladeAnimation.envelope(4, 4));
		assertEquals(0, BladeAnimation.envelope(5, 4));
		assertTrue(BladeAnimation.envelope(4 - 1e-5, 4) < 1e-9);
	}
}

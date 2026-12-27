package de.teamlapen.vampirism.entity.player.vampire;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisguiseHealthPolicyTest {
    @Test void exactRatiosAndClamp() {
        assertEquals(5.0F, DisguiseHealthPolicy.preserveFraction(10.0F, 40.0F, 20.0F));
        assertEquals(10.0F, DisguiseHealthPolicy.preserveFraction(5.0F, 20.0F, 40.0F));
        assertEquals(20.0F, DisguiseHealthPolicy.preserveFraction(40.0F, 40.0F, 20.0F));
        assertEquals(40.0F, DisguiseHealthPolicy.preserveFraction(20.0F, 20.0F, 40.0F));
        assertEquals(0.0F, DisguiseHealthPolicy.preserveFraction(0.0F, 20.0F, 40.0F));
        assertEquals(20.0F, DisguiseHealthPolicy.preserveFraction(99.0F, 40.0F, 20.0F));
        assertEquals(Float.MIN_VALUE, DisguiseHealthPolicy.preserveFraction(Float.MIN_VALUE, 40.0F, 20.0F));
    }

    @Test void fractionalFloatTransitionsCannotIncreaseTheHealthFraction() {
        for (float oldMax : new float[]{1F, 20F, 39.09375F, 61.59375F, 999.5F}) {
            for (float newMax : new float[]{1F, 20F, 39.09375F, 61.59375F, 1024F}) {
                for (int i = 1; i <= 1024; i++) {
                    float oldHealth = oldMax * i / 1024F;
                    float scaled = DisguiseHealthPolicy.preserveFraction(oldHealth, oldMax, newMax);
                    double exactNumerator = (double) oldHealth * newMax;
                    assertTrue((double) scaled * oldMax <= exactNumerator);
                    assertTrue(exactNumerator - (double) scaled * oldMax <= (double) Math.ulp(scaled) * oldMax);
                    assertTrue(scaled > 0.0F && scaled <= newMax);
                    float restored = DisguiseHealthPolicy.preserveFraction(scaled, newMax, oldMax);
                    assertTrue(restored <= oldHealth, "round trip must not heal at float boundaries");
                }
            }
        }
        float starting = 17.12345F;
        float health = starting;
        for (int i = 0; i < 1000; i++) {
            health = DisguiseHealthPolicy.preserveFraction(health, 61.59375F, 39.09375F);
            health = DisguiseHealthPolicy.preserveFraction(health, 39.09375F, 61.59375F);
            assertTrue(health <= starting);
        }
        assertTrue(starting - health <= 2000 * Math.ulp(starting));
    }
}

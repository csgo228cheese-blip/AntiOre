package dev.serverdev.vision.antiore.mask;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OreRulesTest {
    @Test
    void visibleOreIsNeverHidden() {
        assertFalse(OreRules.shouldHide(10, 70, 5, true));
    }

    @Test
    void surfaceBandStaysReal() {
        assertFalse(OreRules.shouldHide(66, 70, 5, false));
        assertTrue(OreRules.shouldHide(65, 70, 5, false));
        assertTrue(OreRules.shouldHide(64, 70, 5, false));
    }

    @Test
    void deepOreIsHiddenWhenOccluded() {
        assertTrue(OreRules.shouldHide(-20, 70, 5, false));
    }

    @Test
    void zeroLayersProtectsOnlyAboveSurface() {
        assertTrue(OreRules.shouldHide(70, 70, 0, false));
        assertFalse(OreRules.shouldHide(71, 70, 0, false));
    }
}
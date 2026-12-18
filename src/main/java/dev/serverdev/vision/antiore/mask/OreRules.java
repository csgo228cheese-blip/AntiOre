package dev.serverdev.vision.antiore.mask;

/**
 * Pure decision rule for one ore block.
 */
public final class OreRules {
    private OreRules() {
    }

    /**
     * @param worldY       ore block Y
     * @param surfaceY     highest non-air block of the column
     * @param surfaceLayers protected band height, same as AntiFreecam
     * @param visible      AntiCore line-of-sight visibility
     */
    public static boolean shouldHide(int worldY, int surfaceY, int surfaceLayers, boolean visible) {
        if (visible) {
            return false;
        }
        return worldY <= surfaceY - surfaceLayers;
    }
}
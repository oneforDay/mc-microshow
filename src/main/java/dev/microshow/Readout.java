package dev.microshow;

/** Formatting shared by the in-world HUD and the settings preview. */
final class Readout {
    private Readout() {}

    static float fraction(float current, float total) {
        if (!Float.isFinite(current) || !Float.isFinite(total) || total <= 0) return 0;
        return Math.clamp(current / total, 0f, 1f);
    }

    static String percent(float progress) {
        if (progress >= 1f) return "100%";
        // Float accumulation can put an exact tick boundary just below an integer.
        return Math.min(99, (int) (fraction(progress, 1) * 100 + 0.0001f)) + "%";
    }

    static String number(double value) {
        if (!Double.isFinite(value)) return "?";
        long tenths = Math.round(value * 10);
        if (tenths == 0 && value > 0) return "<0.1";
        if (tenths % 10 == 0) return Long.toString(tenths / 10);
        return (tenths / 10) + "." + tenths % 10;
    }

    static int filledPixels(int width, float fraction) {
        if (width <= 0 || !(fraction > 0)) return 0;
        if (fraction >= 1f) return width;
        return Math.max(1, (int) (fraction * width));
    }

    // Prediction only. The progress meter itself always uses the game mode's field.
    static int ticksRemaining(float progress, float perTick) {
        if (!(perTick > 0)) return -1;
        if (perTick >= 1) return 0;
        return Math.max(1, (int) Math.ceil((1.0 - progress) / perTick - 0.00001));
    }
}

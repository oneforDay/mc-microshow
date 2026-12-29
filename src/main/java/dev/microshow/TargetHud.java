package dev.microshow;

import dev.microshow.mixin.BossBarAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

final class TargetHud {
    static final int WIDTH = 156;
    static final int HEIGHT = 36;
    static final int MINT = 0xFF68E3CC;
    static final int MUTED = 0xFFB2C7D5;
    static final int AMBER = 0xFFFFC266;
    private static final int WHITE = 0xFFF6FAFF;
    private static final int RED = 0xFFFF697F;
    private static final int GREEN = 0xFFAADB69;
    private static final int START = 37;
    private static final int END = WIDTH - 7;

    private TargetHud() {}

    record Placement(int x, int y) {}

    static Placement place(Settings.Position anchor, int w, int h, int bosses, int good, int other, boolean demo) {
        int x = anchor == Settings.Position.LEFT ? 7 : (w - WIDTH) / 2;
        int y = anchor == Settings.Position.CROSSHAIR ? h / 2 - HEIGHT - 22 : 8;
        // Vanilla starts at y=12 and advances 19 pixels per boss, up to a third of the screen.
        if (bosses > 0 && x + WIDTH > w / 2 - 91) {
            int rows = Math.min(bosses, Math.max(1, (h / 3 - 12 + 18) / 19));
            y = Math.max(y, 24 + (rows - 1) * 19);
        }

        // Each visible effect occupies 24 pixels with a 25-pixel horizontal step.
        // First shift just enough to clear the icons, then use the space below if necessary.
        int top = demo ? 16 : 1;
        int columns = Math.max(y < top + 24 ? good : 0, y < top + 50 && y + HEIGHT > top + 26 ? other : 0);
        int limit = w - 25 * columns - 4 - WIDTH;
        if (columns > 0 && x > limit) {
            if (limit >= 7) x = limit;
            else y = top + (other > 0 ? 50 : 24) + 4;
        }
        if (y + HEIGHT > h / 2 - 12) y = h / 2 + 15;
        return new Placement(x, y);
    }

    static void draw(GuiGraphicsExtractor g, Minecraft mc, Target target, Settings settings) {
        int good = 0, other = 0;
        for (var effect : mc.player.getActiveEffects()) {
            if (!effect.showIcon()) continue;
            if (effect.getEffect().value().isBeneficial()) good++;
            else other++;
        }
        int bosses = ((BossBarAccess) mc.gui.hud.getBossOverlay()).microshow$bars().size();
        Placement pos = place(settings.position, g.guiWidth(), g.guiHeight(), bosses, good, other, mc.isDemo());
        int x = pos.x(), y = pos.y();
        switch (target) {
            case Target.Creature mob -> {
                LivingEntity entity = mob.entity();
                creature(g, mc, settings, x, y, entity, entity.getName().getString(), mob.distance(),
                        entity.getHealth(), entity.getMaxHealth(), entity.getAbsorptionAmount(), entity.getArmorValue());
            }
            case Target.BlockInfo block -> block(g, mc.font, settings, x, y, block.icon(),
                    block.state().getBlock().getName().getString(), block.distance(), block.hint());
        }
    }

    static void creature(GuiGraphicsExtractor g, Minecraft mc, Settings settings, int x, int y, LivingEntity entity,
                         String name, double distance, float health, float maxHealth, float extra, int armor) {
        Font font = mc.font;
        frame(g, x, y);
        if (!settings.portraits || !portrait(g, mc, entity, x + 5, y + 5)) heart(g, x + 9, y + 11, 2);
        header(g, font, x, y + 5, name, settings.distance, distance);
        int row = y + 17;
        int left = x + START, right = x + END;
        heart(g, left, row, 1);
        left += 12;
        String hp = Readout.number(health) + " / " + Readout.number(maxHealth);
        String absorption = extra > 0 ? " +" + Readout.number(extra) : "";
        String defense = Integer.toString(armor);
        int textWidth = font.width(hp) + font.width(absorption);
        if (armor > 0 && textWidth + 15 + font.width(defense) <= right - left) {
            int shieldX = right - font.width(defense) - 10;
            shield(g, shieldX, row);
            g.text(font, defense, shieldX + 10, row, MUTED);
            right = shieldX - 4;
        }
        hp = fit(font, hp, right - left - font.width(absorption));
        g.text(font, hp, left, row, WHITE);
        if (!absorption.isEmpty()) g.text(font, absorption, left + font.width(hp), row, AMBER);
        meter(g, x, y, Readout.fraction(health, maxHealth), RED);
    }

    static void block(GuiGraphicsExtractor g, Font font, Settings settings, int x, int y, ItemStack icon,
                      String name, double distance, BlockHint hint) {
        frame(g, x, y);
        if (!icon.isEmpty()) {
            g.pose().pushMatrix();
            g.pose().translate(x + 8, y + 8);
            g.pose().scale(1.25f);
            g.fakeItem(icon, 0, 0);
            g.pose().popMatrix();
        } else {
            g.outline(x + 12, y + 12, 12, 12, MUTED);
            g.fill(x + 16, y + 16, x + 20, y + 20, MINT);
        }
        hint = hint.forWidth(font, END - START);
        boolean bar = hint.kind() != BlockHint.Kind.IDLE;
        header(g, font, x, y + (bar ? 5 : 7), name, settings.distance, distance);
        int row = y + (bar ? 17 : 21);
        int color = hint.warning() ? AMBER : hint.kind() == BlockHint.Kind.CROP ? GREEN : MINT;
        String value = hint.value().getString();
        String label = hint.label().getString();
        int valueX = x + END - font.width(value);
        label = fit(font, label, valueX - x - START - (value.isEmpty() ? 0 : 4));
        g.text(font, label, x + START, row, hint.warning() && (bar || value.isEmpty()) ? AMBER : MUTED);
        g.text(font, value, valueX, row, color);
        if (bar) meter(g, x, y, hint.progress(), color);
    }

    private static void header(GuiGraphicsExtractor g, Font font, int x, int y, String name, boolean showDistance, double distance) {
        String metric = showDistance ? Readout.number(distance) + " m" : "";
        int right = x + END - font.width(metric);
        String title = fit(font, name.replace('\n', ' ').replace('\r', ' '), right - x - START - (showDistance ? 6 : 0));
        g.text(font, title, x + START, y, WHITE);
        if (showDistance) g.text(font, metric, right, y, MUTED);
    }

    private static String fit(Font font, String text, int width) {
        if (width <= 0) return "";
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    private static boolean portrait(GuiGraphicsExtractor g, Minecraft mc, LivingEntity entity, int x, int y) {
        // Use a fresh GUI render state. Rotating the actual entity would change the world view.
        var state = mc.getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, g.partialTicks());
        if (!(state instanceof LivingEntityRenderState living)) return false;
        float size = Math.max(living.boundingBoxHeight, living.boundingBoxWidth * 1.2f);
        if (!(size > 0) || !Float.isFinite(size)) return false;
        living.nameTag = null;
        living.scoreText = null;
        living.leashStates = null;
        living.outlineColor = 0;
        living.displayFireAnimation = false;
        living.shadowPieces.clear();
        EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x, y, x + 26, y + 26, 22f / size, 0, 0, living);
        return true;
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y) {
        int r = x + WIDTH, b = y + HEIGHT;
        g.fill(x + 2, y + 2, r - 2, b + 2, 0x60010710);
        g.fill(x + 1, y, r - 1, b, 0xD0445869);
        g.fill(x, y + 1, x + 1, b - 1, 0xD0445869);
        g.fill(r - 1, y + 1, r, b - 1, 0xD0445869);
        g.fillGradient(x + 1, y + 1, r - 1, b - 1, 0xF11A2734, 0xF00B141F);
        g.fill(x + 2, y + 1, r - 2, y + 2, 0x213EB5D6);
        g.fillGradient(x + 5, y + 5, x + 31, y + 31, 0xFF0E1823, 0xFF263945);
        g.outline(x + 4, y + 4, 28, 28, 0xFF374C5A);
    }

    private static void meter(GuiGraphicsExtractor g, int x, int y, float value, int color) {
        int left = x + START, top = y + 28;
        int width = END - START, filled = Readout.filledPixels(width, value);
        g.fill(left, top, left + width, top + 4, 0xFF394757);
        if (filled > 0) {
            g.fill(left, top, left + filled, top + 4, color);
            g.fill(left, top, left + filled, top + 1, 0x50FFFFFF);
            g.fill(left, top + 3, left + filled, top + 4, 0x50021122);
        }
        for (int i = 1; i < 4; i++) {
            int notch = left + i * width / 4;
            g.fill(notch, top, notch + 1, top + 4, 0x820B141F);
        }
    }

    private static void heart(GuiGraphicsExtractor g, int x, int y, int s) {
        g.fill(x + s, y, x + 4*s, y + s, RED);
        g.fill(x + 5*s, y, x + 8*s, y + s, RED);
        g.fill(x, y + s, x + 9*s, y + 3*s, RED);
        for (int i = 1; i <= 4; i++) {
            g.fill(x + i*s, y + (2+i)*s, x + (9-i)*s, y + (3+i)*s, i < 3 ? RED : 0xFFD84160);
        }
        g.fill(x + s, y + s, x + 3*s, y + 2*s, 0xFFFFB8BC);
    }

    private static void shield(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 7, y + 5, MUTED);
        g.fill(x + 1, y + 5, x + 6, y + 6, MUTED);
        g.fill(x + 2, y + 6, x + 5, y + 7, MUTED);
        g.fill(x + 3, y + 1, x + 6, y + 5, 0xFF6686A1);
    }
}

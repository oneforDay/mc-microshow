package dev.microshow;

import static dev.microshow.Microshow.tr;

import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class SettingsScreen extends Screen {
    private static final int HEIGHT = 222;
    private final ItemStack ore = new ItemStack(Items.DIAMOND_ORE);
    private final BlockHint preview = new BlockHint(BlockHint.Kind.MINING, tr("remaining", "0.8"),
            Component.literal("62%"), 0.62f, false);
    private Settings draft;
    private int left, top, span;
    private boolean saveFailed;

    SettingsScreen(Settings current) {
        super(tr("title"));
        draft = current;
    }

    @Override
    protected void init() {
        span = Math.min(342, width - 32);
        left = (width - span) / 2;
        top = (height - HEIGHT) / 2;

        option(0, "power", () -> flag(draft.enabled), () -> draft.enabled = !draft.enabled);
        option(1, "position", () -> choice(draft.position), () -> draft.position = next(draft.position));
        option(2, "mobs", () -> flag(draft.mobs), () -> draft.mobs = !draft.mobs);
        option(3, "players", () -> flag(draft.players), () -> draft.players = !draft.players);
        option(4, "range", () -> draft.range == Settings.Range.VANILLA
                ? tr("vanilla") : tr("meters", draft.range.distance), () -> draft.range = next(draft.range));
        option(5, "blocks", () -> choice(draft.blocks), () -> draft.blocks = next(draft.blocks));
        option(6, "distance", () -> flag(draft.distance), () -> draft.distance = !draft.distance);
        option(7, "portraits", () -> flag(draft.portraits), () -> draft.portraits = !draft.portraits);

        int third = (span - 12) / 3, row = top + 191;
        addRenderableWidget(Button.builder(tr("reset"), b -> {
            draft = new Settings();
            saveFailed = false;
            rebuildWidgets();
        }).bounds(left, row, third, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(left + third + 6, row, third, 20).build());
        addRenderableWidget(Button.builder(tr("save"), b -> {
            if (Microshow.apply(draft)) onClose();
            else saveFailed = true;
        }).bounds(left + span - third, row, third, 20).build());
    }

    private void option(int slot, String key, Supplier<Component> value, Runnable advance) {
        int w = (span - 6) / 2;
        int x = left + (slot % 2) * (w + 6);
        int y = top + 73 + (slot / 2) * 24;
        Button button = addRenderableWidget(Button.builder(tr(key, value.get()), b -> {
            advance.run();
            b.setMessage(tr(key, value.get()));
        }).bounds(x, y, w, 20).build());
        button.setTooltip(Tooltip.create(tr(key + ".tip")));
    }

    private static Component flag(boolean on) {
        return tr(on ? "on" : "off").copy().withColor(on ? TargetHud.MINT : 0xFFB6AC);
    }

    private static Component choice(Enum<?> value) {
        return tr(value.name().toLowerCase(Locale.ROOT));
    }

    private static <E extends Enum<E>> E next(E value) {
        E[] options = value.getDeclaringClass().getEnumConstants();
        return options[(value.ordinal() + 1) % options.length];
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mid = width / 2;
        g.fillGradient(left - 11, top, left + span + 11, top + HEIGHT, 0xF3263542, 0xF6101924);
        g.outline(left - 11, top, span + 22, HEIGHT, 0xFF506576);
        g.fill(left - 10, top + 1, left + span + 10, top + 3, TargetHud.MINT);
        g.centeredText(font, title, mid, top + 11, TargetHud.MINT);
        boolean pair = span >= TargetHud.WIDTH * 2 + 6 && minecraft.player != null;
        if (pair) {
            TargetHud.creature(g, minecraft, draft, mid - TargetHud.WIDTH - 4, top + 27, minecraft.player,
                    tr("preview.player").getString(), 3.4, 14, 20, 2, 8);
        }
        TargetHud.block(g, font, draft, pair ? mid + 4 : mid - TargetHud.WIDTH / 2, top + 27, ore,
                tr("preview.ore").getString(), 2.1, preview);
        g.centeredText(font, tr(saveFailed ? "save_failed" : "hint"), mid, top + 173,
                saveFailed ? TargetHud.AMBER : TargetHud.MUTED);
        super.extractRenderState(g);
    }
}

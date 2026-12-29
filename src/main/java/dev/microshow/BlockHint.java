package dev.microshow;

import static dev.microshow.Microshow.tr;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

record BlockHint(Kind kind, Component label, Component value, float progress, boolean warning) {
    enum Kind { IDLE, MINING, CROP }

    BlockHint forWidth(Font font, int width) {
        if (kind == Kind.IDLE && warning && !value.getString().isEmpty()
                && font.width(label) + font.width(value) + 4 > width) {
            return new BlockHint(kind, tr("use_tool", label), Component.empty(), 0, true);
        }
        return this;
    }

    static BlockHint describe(Minecraft mc, BlockPos pos, BlockState state, boolean mining, float raw) {
        var player = mc.player;
        if (!mining) {
            float growth = growth(state);
            if (growth >= 0) {
                return new BlockHint(Kind.CROP, tr(growth >= 1 ? "ripe" : "growing"),
                        Component.literal(Readout.percent(growth)), growth, false);
            }
        }
        if (player.isSpectator()) return message("spectator", false);
        if (player.isCreative()) return message("creative", false);
        if (state.getDestroySpeed(mc.level, pos) < 0) return message("unbreakable", true);
        if (player.blockActionRestricted(mc.level, pos, mc.gameMode.getPlayerMode())) return message("restricted", true);

        boolean wrongTool = !player.hasCorrectToolForDrops(state);
        float progress = Readout.fraction(raw, 1f);
        int ticks = Readout.ticksRemaining(progress, state.getDestroyProgress(player, mc.level, pos));
        if (mining) {
            Component label = wrongTool ? tr("wrong_tool") :
                    ticks > 0 ? tr("remaining", Readout.number(ticks / 20.0)) : tr("breaking");
            return new BlockHint(Kind.MINING, label, Component.literal(Readout.percent(progress)), progress, wrongTool);
        }

        Component value = wrongTool ? tr("wrong_tool") :
                ticks < 0 ? Component.empty() : ticks == 0 ? tr("instant") : tr("time", Readout.number(ticks / 20.0));
        return new BlockHint(Kind.IDLE, tool(state), value, 0, wrongTool);
    }

    private static BlockHint message(String key, boolean warning) {
        return new BlockHint(Kind.IDLE, tr(key), Component.empty(), 0f, warning);
    }

    private static Component tool(BlockState state) {
        if (state.is(Blocks.COBWEB)) return tr("tool.web");
        if (state.is(BlockTags.SWORD_INSTANTLY_MINES)) return tr("tool.sword");
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) return tr("tool.diamond");
            if (state.is(BlockTags.NEEDS_IRON_TOOL)) return tr("tool.iron");
            if (state.is(BlockTags.NEEDS_STONE_TOOL)) return tr("tool.stone");
            return tr("tool.pickaxe");
        }
        if (state.is(BlockTags.WOOL) || state.is(BlockTags.LEAVES)) return tr("tool.shears");
        if (state.is(BlockTags.MINEABLE_WITH_AXE)) return tr("tool.axe");
        if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) return tr("tool.shovel");
        if (state.is(BlockTags.MINEABLE_WITH_HOE)) return tr("tool.hoe");
        if (state.is(BlockTags.SWORD_EFFICIENT)) return tr("tool.sword");
        return tr(state.requiresCorrectToolForDrops() ? "tool.required" : "tool.hand");
    }

    // An arbitrary AGE property is not necessarily crop growth (e.g. fire or cactus).
    static float growth(BlockState state) {
        return switch (state.getBlock()) {
            case CropBlock crop -> Readout.fraction(crop.getAge(state), crop.getMaxAge());
            case PitcherCropBlock crop -> Readout.fraction(state.getValue(PitcherCropBlock.AGE), PitcherCropBlock.MAX_AGE);
            case NetherWartBlock wart -> Readout.fraction(state.getValue(NetherWartBlock.AGE), NetherWartBlock.MAX_AGE);
            case SweetBerryBushBlock bush -> Readout.fraction(state.getValue(SweetBerryBushBlock.AGE), SweetBerryBushBlock.MAX_AGE);
            case CocoaBlock cocoa -> Readout.fraction(state.getValue(CocoaBlock.AGE), CocoaBlock.MAX_AGE);
            case StemBlock stem -> Readout.fraction(state.getValue(StemBlock.AGE), StemBlock.MAX_AGE);
            default -> -1;
        };
    }
}

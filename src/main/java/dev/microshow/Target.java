package dev.microshow;

import dev.microshow.mixin.MiningAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

sealed interface Target {
    double distance();
    boolean stillValid(Minecraft mc);

    record Creature(LivingEntity entity, double distance, Entity hitPart, int extraRange) implements Target {
        boolean distant() { return extraRange > 0; }

        @Override
        public boolean stillValid(Minecraft mc) {
            if (entity.level() != mc.level || !entity.isAlive() || entity.isSpectator() || entity.isInvisibleTo(mc.player)) return false;
            if (mc.hitResult instanceof EntityHitResult hit) return owner(hit.getEntity()) == entity;
            if (!distant() || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) return false;

            // Distant targets and empty sky are both vanilla misses. Between ticks check only
            // the previously hit part, without scanning the level again on every frame.
            Entity camera = mc.getCameraEntity();
            if (camera == null || camera == entity || hitPart.isRemoved()) return false;
            var start = camera.getEyePosition();
            var box = hitPart.getBoundingBox().inflate(hitPart.getPickRadius());
            if (box.contains(start)) return hitPart.canBePickedFromInside();
            return box.clip(start, start.add(camera.getViewVector(1f).scale(extraRange))).isPresent();
        }
    }

    record BlockInfo(BlockPos pos, BlockState state, double distance, ItemStack icon, BlockHint hint) implements Target {
        @Override
        public boolean stillValid(Minecraft mc) {
            // A MISS can also be a BlockHitResult. Never reuse its coordinates as a target.
            return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                    && pos.equals(hit.getBlockPos()) && mc.level.getBlockState(pos) == state
                    && (hint.kind() != BlockHint.Kind.MINING || miningHere(mc.gameMode, pos));
        }
    }

    static Target read(Minecraft mc, Settings settings) {
        HitResult hit = mc.hitResult;
        Entity camera = mc.getCameraEntity();
        if (hit == null || camera == null || !settings.enabled) return null;

        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            if (settings.blocks == Settings.Blocks.OFF) return null;
            BlockPos pos = block.getBlockPos();
            boolean mining = miningHere(mc.gameMode, pos);
            if (!mining && settings.blocks == Settings.Blocks.MINING) return null;
            BlockState state = mc.level.getBlockState(pos);
            if (state.isAir()) return null;
            float progress = mining ? ((MiningAccess) mc.gameMode).microshow$progress() : 0;
            BlockHint hint = BlockHint.describe(mc, pos, state, mining, progress);
            if (settings.blocks == Settings.Blocks.MINING && hint.kind() != BlockHint.Kind.MINING) return null;
            ItemStack icon = state.getBlock().asItem().getDefaultInstance();
            if (icon.isEmpty()) icon = state.getCloneItemStack(mc.level, pos, false);
            return new BlockInfo(pos, state, camera.getEyePosition().distanceTo(hit.getLocation()), icon, hint);
        }

        if (!settings.mobs && !settings.players) return null;
        boolean distant = hit.getType() == HitResult.Type.MISS;
        if (distant && settings.range.distance > 0) hit = visibleEntity(camera, settings.range.distance);
        if (!(hit instanceof EntityHitResult entityHit)) return null;
        Entity entity = owner(entityHit.getEntity());
        if (!(entity instanceof LivingEntity living) || living == mc.player || living == camera
                || living instanceof ArmorStand || living.isSpectator() || !living.isAlive()
                || living.isInvisibleTo(mc.player)) return null;
        if (living instanceof Player ? !settings.players : !settings.mobs) return null;
        return new Creature(living, camera.getEyePosition().distanceTo(hit.getLocation()),
                entityHit.getEntity(), distant ? settings.range.distance : 0);
    }

    static boolean miningHere(MultiPlayerGameMode mode, BlockPos pos) {
        return mode.isDestroying() && pos.equals(((MiningAccess) mode).microshow$target());
    }

    private static Entity owner(Entity entity) {
        return entity instanceof EnderDragonPart part ? part.parentMob : entity;
    }

    private static EntityHitResult visibleEntity(Entity camera, int range) {
        // End the ray at the first block outline. Never replace Minecraft's actual hit result.
        var start = camera.getEyePosition();
        var end = camera.pick(range, 1f, false).getLocation();
        var bounds = camera.getBoundingBox().expandTowards(end.subtract(start)).inflate(1);
        return ProjectileUtil.getEntityHitResult(camera, start, end, bounds,
                EntitySelector.CAN_BE_PICKED, start.distanceToSqr(end));
    }
}

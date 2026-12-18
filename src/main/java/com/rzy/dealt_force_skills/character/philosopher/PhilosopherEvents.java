package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.registry.ModGameRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraftforge.common.Tags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.brewing.PlayerBrewedPotionEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "dealt_force_skills")
public final class PhilosopherEvents {
    private static Philosopher combatant(net.minecraft.world.entity.Entity entity) {
        if (!(entity instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return null;
        return Philosopher.get(player);
    }

    private PhilosopherEvents() { }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!player.isAlive() || player.isSpectator() || !Philosopher.selected(player)) {
            if (Philosopher.ACTIVE.containsKey(player)) Philosopher.deselect(player);
            else if (!player.isAlive() || player.isSpectator()) Philosopher.cleanup(player);
            return;
        }
        Philosopher state = Philosopher.get(player);
        try {
            state.tick();
        } catch (RuntimeException exception) {
            Philosopher.cleanup(player);
            com.mojang.logging.LogUtils.getLogger().error("Philosopher action interrupted", exception);
        }
    }

    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().contains(Insight.ROOT))
            event.getEntity().getPersistentData().put(Insight.ROOT, Insight.data(event.getOriginal()).copy());
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof LivingEntity living) Philosopher.cleanup(living);
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer observer) || !(event.getTarget() instanceof LivingEntity entity)) return;
        Grapple held = Philosopher.HELD.get(entity);
        if (held != null) held.tracking(observer);
        Philosopher actor = Philosopher.ACTIVE.get(entity);
        if (actor != null) { actor.grapple.tracking(observer); actor.solo.tracking(observer); }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { Philosopher.cleanup(event.getEntity()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { Philosopher.cleanup(event.getEntity()); }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void teleport(EntityTeleportEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide) {
            Philosopher state = Philosopher.ACTIVE.get(living);
            if (state != null && state.wall.active()) return;
            Philosopher.cleanup(living);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void defend(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        Philosopher state = combatant(event.getEntity());
        if (state != null && state.wall.valid()) {
            if (!event.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) state.wall.absorb(event.getAmount());
            event.setCanceled(true);
        } else if (state != null && state.moves.guard(event.getSource(), event.getAmount())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void damage(LivingHurtEvent event) {
        Philosopher wielder = combatant(event.getSource().getEntity());
        if (wielder != null && wielder.player != event.getEntity()) {
            float amount = wielder.moves.weapon(event.getEntity(), event.getSource(), event.getAmount());
            event.setAmount(wielder.growth.outgoing(amount, wielder.momentum));
        }
        Philosopher state = combatant(event.getEntity());
        if (state == null) return;
        event.setAmount((float)(event.getAmount() * (1 - state.momentum * 0.005)));
        if (state.moves.rotating()) event.setAmount(event.getAmount() * 0.4F);
        else if (state.moves.rushing() || state.moves.charging()) event.setAmount(event.getAmount() * 0.5F);
        if (state.form() == 3) event.setAmount(state.insight.incoming(event.getSource().getMsgId(), event.getAmount(), state.level() == 6));
    }

    @SubscribeEvent
    public static void heal(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && Philosopher.selected(player)) {
            event.setAmount(event.getAmount() * (2 + ModGameRules.effectiveExperienceLevel(player) * 0.05F));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void loot(LivingDropsEvent event) {
        if (event.getEntity() instanceof Player || !(event.getSource().getEntity() instanceof ServerPlayer killer)) return;
        int multiplier = Philosopher.lootMultiplier(killer);
        if (multiplier <= 1) return;
        for (ItemEntity drop : java.util.List.copyOf(event.getDrops())) {
            Philosopher.multiplyLoot(drop.getItem(), multiplier, stack -> event.getDrops().add(
                    new ItemEntity(drop.level(), drop.getX(), drop.getY(), drop.getZ(), stack)));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void experience(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof Player || !(event.getAttackingPlayer() instanceof ServerPlayer killer)) return;
        long amount = (long)event.getDroppedExperience() * Philosopher.lootMultiplier(killer);
        event.setDroppedExperience((int)Math.min(Integer.MAX_VALUE, amount));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void confirmed(LivingDamageEvent event) {
        if (event.getAmount() <= 0 || event.getEntity().level().isClientSide) return;
        Philosopher victim = Philosopher.ACTIVE.get(event.getEntity());
        if (victim != null) {
            event.setAmount(victim.growth.limit(event.getAmount()));
        }
        float dealt = Math.min(event.getEntity().getHealth(), event.getAmount());
        if (dealt <= 0) return;
        if (victim != null) {
            if (event.getSource().getEntity() instanceof LivingEntity source && victim.moves.hostile(source)) victim.combat();
            if (victim.form() == 3) victim.insight.adapt(event.getSource().getMsgId());
            victim.workshop.cancel(false);
            victim.engineering.cancel(false);
            if (victim.grapple.choking()) victim.grapple.free();
            if (victim.player.getRandom().nextInt(5) == 0) victim.sound(event.getAmount() >= 6 ? "hurt_heavy"
                    : victim.player.getRandom().nextBoolean() ? "hurt_1" : "hurt_2");
        }
        Philosopher attacker = Philosopher.ACTIVE.get(event.getSource().getEntity());
        if (attacker != null && attacker.moves.strikeTarget(event.getEntity())) {
            attacker.momentum = Math.min(100, attacker.momentum + attacker.growth.recover(dealt));
            attacker.combat();
            attacker.moves.weaponHit(event.getEntity());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide) return;
        if (dead instanceof ServerPlayer player && Philosopher.selected(player)) PhilosopherAudio.play(player, "death");
        if (event.getSource().getEntity() instanceof ServerPlayer killer && killer != dead && killer.isAlive()
                && Philosopher.selected(killer)) PhilosopherAudio.kill(killer);
        Philosopher.cleanup(dead);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent event) {
        Philosopher state = Philosopher.ACTIVE.get(event.getEntity());
        if (Philosopher.HELD.containsKey(event.getEntity()) || state != null && (state.wall.active() || state.grapple.target != null
                || state.exert() && (state.freeHand() || state.crushPick()) || state.moves.rotating())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (Philosopher.enclosed(event.getEntity()) || Philosopher.HELD.containsKey(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (Philosopher.enclosed(event.getEntity()) || Philosopher.HELD.containsKey(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (Philosopher.enclosed(event.getEntity()) || Philosopher.HELD.containsKey(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (Philosopher.enclosed(event.getEntity()) || Philosopher.HELD.containsKey(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (Philosopher.enclosed(event.getEntity()) || Philosopher.HELD.containsKey(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent public static void fall(LivingFallEvent event) {
        Philosopher state = Philosopher.ACTIVE.get(event.getEntity());
        if (Philosopher.HELD.containsKey(event.getEntity()) || state != null && state.grapple.animating()) event.setCanceled(true);
        else if (state != null) event.setDamageMultiplier(event.getDamageMultiplier() * state.moves.fall(event.getDistance()));
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void knock(LivingKnockBackEvent event) {
        Philosopher state = Philosopher.ACTIVE.get(event.getEntity());
        if (state == null) return;
        if (state.moves.anchored() || state.moves.charging()) { event.setCanceled(true); return; }
        if (state.form() == 6 && state.exert()) event.setStrength(event.getStrength() * 0.4F);
        if (state.moves.rushing()) event.setStrength(event.getStrength() * 0.15F);
        if (!(event.getStrength() > 0)) return;
        state.moves.knockback(event.getStrength());
        state.momentum *= 0.5;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getPlacedBlock().isAir()) return;
        Philosopher state = Philosopher.get(player);
        if (state != null && state.engineering.transferring()) return;
        Engineering.mark(player.serverLevel(), event.getPos());
        if (state == null || !state.insight.eligible()) return;
        String key = player.level().dimension().location() + ":" + event.getPos().asLong();
        state.insight.discover("Placed", key, 4096);
        state.insight.earn(6, 1, 1);
    }

    private static boolean harvest(BlockState block) {
        if (block.getBlock() instanceof CropBlock crop) return crop.isMaxAge(block);
        if (block.is(Blocks.NETHER_WART)) return block.getValue(NetherWartBlock.AGE) == 3;
        if (block.is(Blocks.COCOA)) return block.getValue(CocoaBlock.AGE) == 2;
        if (block.is(Blocks.SWEET_BERRY_BUSH)) return block.getValue(SweetBerryBushBlock.AGE) >= 2;
        return block.is(Blocks.MELON) || block.is(Blocks.PUMPKIN) || block.is(Blocks.SUGAR_CANE)
                || block.is(Blocks.CACTUS) || block.is(Blocks.BAMBOO) || block.is(Blocks.KELP) || block.is(Blocks.KELP_PLANT);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mined(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || player.isCreative()) return;
        Philosopher state = Philosopher.get(player);
        if (state == null) return;
        if (state.engineering.transferring()) return;
        BlockState block = event.getState();
        if (harvest(block)) {
            state.insight.earn(5, 1, 1);
            state.moves.beat("harvest");
            return;
        }
        boolean ore = block.is(Tags.Blocks.ORES);
        if ((ore || block.is(BlockTags.MINEABLE_WITH_PICKAXE) || block.is(BlockTags.MINEABLE_WITH_SHOVEL))
                && player.hasCorrectToolForDrops(block)) {
            Engineering.mark(player.serverLevel(), event.getPos());
            state.insight.earn(2, 1, ore ? 4 : 1);
        }
    }
    @SubscribeEvent public static void eat(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getItem().isEdible()) return;
        Philosopher state = Philosopher.get(player);
        if (state == null || !state.insight.eligible()) return;
        state.insight.discover("Foods", BuiltInRegistries.ITEM.getKey(event.getItem().getItem()).toString(), 8);
        state.insight.earn(5, 0, 3);
        if (state.form() == 5) {
            var food = event.getItem().getFoodProperties(player);
            if (food != null) com.rzy.dealt_force_skills.stamina.StaminaManager.recover(player,
                    food.getNutrition() * state.rank(2, 2.5, 3, 3.5, 4, 6));
        }
    }
    @SubscribeEvent public static void brew(PlayerBrewedPotionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && Philosopher.selected(player)) Philosopher.get(player).insight.earn(7, 1, 4);
    }
    @SubscribeEvent public static void repair(AnvilRepairEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Philosopher.selected(player)) return;
        if (!event.getLeft().isDamageableItem() || event.getOutput().isEmpty() || !event.getOutput().is(event.getLeft().getItem())
                || event.getOutput().getMaxDamage() != event.getLeft().getMaxDamage()) return;
        int gain = event.getLeft().getDamageValue() - event.getOutput().getDamageValue();
        Philosopher.get(player).insight.repaired(gain);
    }
    @SubscribeEvent public static void advancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Philosopher.selected(player)
                || event.getAdvancement().getDisplay() == null) return;
        Insight insight = Philosopher.get(player).insight;
        if (insight.discover("Advancements", event.getAdvancement().getId().toString(), 256)) insight.earn(0, 0, 30);
    }
}

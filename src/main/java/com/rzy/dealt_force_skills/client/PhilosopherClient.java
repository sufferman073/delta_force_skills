package com.rzy.dealt_force_skills.client;

import com.rzy.dealt_force_skills.character.ModCharacters;
import com.rzy.dealt_force_skills.character.philosopher.PhilosopherAudio;
import com.rzy.dealt_force_skills.character.philosopher.Physique;
import com.rzy.dealt_force_skills.client.character.ClientCharacterSelectionState;
import com.rzy.dealt_force_skills.network.C2S_PhilosopherInput;
import com.rzy.dealt_force_skills.network.NetworkHandler;
import com.rzy.dealt_force_skills.registry.ModSounds;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import java.util.*;
import static com.rzy.dealt_force_skills.character.philosopher.Philosopher.*;

@EventBusSubscriber(modid = "dealt_force_skills", value = Dist.CLIENT)
public final class PhilosopherClient {
    private static CompoundTag state = new CompoundTag();
    private static net.minecraft.client.player.LocalPlayer pinned;
    private static long pinnedUntil;

    public static boolean anchored(net.minecraft.client.player.LocalPlayer player) {
        return pinned == player && player.isAlive() && !player.isSpectator() && selected()
                && player.tickCount < pinnedUntil && state.getBoolean("wall")
                && player.blockPosition().asLong() == state.getLong("wallPos");
    }
    private static boolean force, use, jump, grip, sneak, core, sprint;
    private static int pendingThrow, holdUntil, stateTick;
    private static boolean attackHeld, rearm;
    private static int lastDirection = -1;
    static CompoundTag snapshot() { return state; }
    private static final Map<UUID, Voice> voices = new HashMap<>();
    private record Voice(SimpleSoundInstance instance, long until, String name) { }
    private PhilosopherClient() { }
    static boolean selected() { return ClientCharacterSelectionState.isSelectedCharacter(ModCharacters.PHILOSOPHER_ID); }

    public static void receive(CompoundTag data) {
        Minecraft minecraft = Minecraft.getInstance();
        if (data.contains("impact")) { PhilosopherEffects.hit(minecraft, data); return; }
        if (data.contains("motion")) { PhilosopherPose.receive(minecraft.level, data); return; }
        if (data.contains("voice")) { sound(minecraft, data); return; }
        if (data.getBoolean("recipeUpdate")) {
            if (minecraft.screen instanceof Nippori menu) menu.preview = data.copy();
            return;
        }
        pinned = data.getBoolean("wall") && data.contains("wallPos") ? minecraft.player : null;
        pinnedUntil = pinned == null ? 0 : pinned.tickCount + 64;
        state = data;
        stateTick = minecraft.player == null ? 0 : minecraft.player.tickCount;
        if (data.getBoolean("page")) minecraft.setScreen(new Nippori());
    }

    private static void sound(Minecraft minecraft, CompoundTag data) {
        if (minecraft.level == null) return;
        String name = data.getString("voice");
        UUID speaker = data.getUUID("speaker");
        var manager = minecraft.getSoundManager();
        var entry = ModSounds.PHILOSOPHER_SOUNDS.get(name);
        if (entry == null) return;
        long now = minecraft.level.getGameTime();
        Voice old = voices.get(speaker);
        boolean effect = switch (name) {
            case "manan_realm" -> true;
            case "heavy_punch", "low_kick", "heavy_impact", "block", "storm_land", "wall_slam", "bacon_quake", "slide_sweep" -> true;
            default -> false;
        };
        if (old != null && old.until > now && !effect) {
            if (old.name.equals("death")) return;
            if (!name.equals("death") && !name.equals("kill_mob") && !name.equals("van_unlock")
                    && !(name.equals("atalang") && old.name.equals("exert"))
                    && !(name.equals("knockdown") && old.name.startsWith("hurt_"))
                    && !name.equals("van_fantasy") && !name.equals("storm_lift") && !name.equals("release")
                    && !name.endsWith("_peak") && !name.equals("van_domain") && !name.equals("reversal")) return;
            manager.stop(old.instance);
        }
        float volume = name.equals("manan_realm") ? 0.32F : name.equals("slide_sweep") ? 0.55F : 1F;
        var sound = new SimpleSoundInstance(entry.get(), SoundSource.PLAYERS, volume,
                1F, RandomSource.create(), data.getDouble("x"), data.getDouble("y"), data.getDouble("z"));
        manager.play(sound);
        if (!effect) voices.put(speaker, new Voice(sound, now + PhilosopherAudio.DURATIONS.get(name), name));
    }

    private static int direction() {
        var options = Minecraft.getInstance().options;
        return (options.keyUp.isDown() ? 1 : 0) | (options.keyDown.isDown() ? 2 : 0)
                | (options.keyLeft.isDown() ? 4 : 0) | (options.keyRight.isDown() ? 8 : 0);
    }
    static void send(int action) {
        lastDirection = direction();
        NetworkHandler.sendToServer(new C2S_PhilosopherInput(action, lastDirection));
    }
    private static boolean clicked(KeyMapping key) {
        boolean clicked = false;
        while (key != null && key.consumeClick()) clicked = true;
        return clicked;
    }
    static void updateVisuals(Minecraft minecraft) {
        PhilosopherPose.tick(minecraft.level);
        if (minecraft.level != null) voices.values().removeIf(voice -> voice.until <= minecraft.level.getGameTime());
        else voices.clear();
        if (minecraft.player == null || !minecraft.player.isAlive() || minecraft.player.isSpectator() || !selected()) {
            force = grip = jump = use = sneak = core = sprint = false;
            pendingThrow = holdUntil = 0;
            attackHeld = rearm = false;
            lastDirection = -1;
            pinned = null;
            if (!state.isEmpty()) state = new CompoundTag();
        }
    }
    static void tick(Minecraft minecraft) {
        if (!selected() || minecraft.player == null || !minecraft.player.isAlive() || minecraft.player.isSpectator()) return;
        KeyMapping first = KeybindRegister.activeKey(1), second = KeybindRegister.activeKey(2), ultimate = KeybindRegister.CORE_SKILL;
        boolean active = minecraft.screen == null && !minecraft.player.isSpectator();
        boolean nextForce = active && second != null && second.isDown();
        boolean nextGrip = active && first != null && first.isDown();
        boolean nextUse = active && minecraft.options.keyUse.isDown();
        boolean nextJump = active && minecraft.options.keyJump.isDown();
        boolean nextSneak = active && minecraft.options.keyShift.isDown();
        boolean nextCore = active && ultimate != null && ultimate.isDown();
        boolean pressCore = (clicked(ultimate) || nextCore) && !core;
        boolean pressGrip = clicked(first) || nextGrip && !grip;
        boolean pressForce = clicked(second) || nextForce && !force;
        if (!active || !minecraft.options.keyAttack.isDown()) attackHeld = false;
        if (!active) holdUntil = 0;
        if (active && pressForce && (pendingThrow != 0 || pressGrip || nextJump && !jump))
            holdUntil = minecraft.player.tickCount + 3;
        boolean keepForce = nextForce || minecraft.player.tickCount < holdUntil;
        if (force && !keepForce) send(END);
        if (use && !nextUse && pendingThrow != USE) { send(STOP_USE); use = false; }
        if (grip && !nextGrip) send(RELEASE_GRIP);
        if (active) {
            if (direction() != lastDirection || (state.getBoolean("wall") || state.getBoolean("grip") || nextForce || nextGrip)
                    && minecraft.player.tickCount % 4 == 0) send(0);
            if (pressForce) {
                rearm = state.getInt("exertCd") > 0 && keepForce;
                send(BEGIN);
                if (!keepForce) send(END);
            } else if (rearm && keepForce && state.getInt("exertCd") == 0) {
                if (!state.getBoolean("force") && !state.getBoolean("held")) send(BEGIN);
                rearm = false;
            }
            if (pressCore) send(state.contains("nextAction") ? state.getInt("nextAction") : CORE);
            else if (pressGrip) {
                send(GRIP);
                if (!nextGrip) send(RELEASE_GRIP);
                if (pendingThrow != 0 && !state.getBoolean("grip") && !state.getBoolean("wall")) {
                    send(pendingThrow);
                    if (pendingThrow == USE && !nextUse) { send(STOP_USE); use = false; }
                }
            }
            else if (pendingThrow != 0) {
                send(pendingThrow);
                if (pendingThrow == USE && !nextUse) { send(STOP_USE); use = false; }
            }
            else if (nextJump && !jump) send(JUMP);
            else if (nextSneak && !sneak) send(SNEAK);
            else if (minecraft.options.keySprint.isDown() && !sprint) send(11);
        }
        if (pendingThrow == USE && (!active || pressCore || pressGrip && (state.getBoolean("grip") || state.getBoolean("wall")))) use = false;
        pendingThrow = 0;
        sprint = active && minecraft.options.keySprint.isDown();
        if (!keepForce) rearm = false;
        force = keepForce; grip = nextGrip; jump = nextJump; sneak = nextSneak; core = nextCore;
    }

    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!selected() || minecraft.player == null || minecraft.screen != null || !(event.isUseItem() || event.isAttack())) return;
        KeyMapping first = KeybindRegister.activeKey(1), second = KeybindRegister.activeKey(2);
        boolean pressing = force || second != null && second.isDown();
        boolean grabbing = grip || first != null && first.isDown();
        boolean crush = event.isAttack() && pressing && Physique.crushPick(state.getInt("form"),
                state.getInt("rank"), minecraft.player.getMainHandItem());
        boolean counterWork = event.isAttack() && state.getBoolean("counterWork") && pressing
                && minecraft.player.getOffhandItem().is(net.minecraft.world.item.Items.STONECUTTER)
                && !minecraft.player.getMainHandItem().isEmpty() && !minecraft.player.getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS)
                && !minecraft.player.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES);
        if (!crush && !counterWork && !state.getBoolean("wall") && !state.getBoolean("held") && !state.getBoolean("grip") && !grabbing
                && (!pressing || !minecraft.player.getMainHandItem().isEmpty())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.getHand() != InteractionHand.MAIN_HAND || state.getBoolean("held")) return;
        if (pendingThrow != 0) return;
        if (event.isAttack() && !attackHeld) { pendingThrow = ATTACK; attackHeld = true; }
        if (event.isUseItem() && !use) { pendingThrow = USE; use = true; }
    }

    @SubscribeEvent
    public static void camera(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        Minecraft game = Minecraft.getInstance();
        if (!selected() || game.player == null || game.getCameraEntity() != game.player || game.screen != null
                || !game.options.getCameraType().isFirstPerson() || game.player.isScoping() || !game.options.bobView().get()) return;
        float impulse = PhilosopherEffects.impulse(game.player, ClientRenderCompat.partialTick(event.getPartialTick()));
        event.setPitch(event.getPitch() - impulse);
        event.setRoll(event.getRoll() + impulse * 0.38F);
    }

    static void render(GuiGraphics graphics, int anchorX, int anchorY, int slot) {
        if (state.isEmpty() || Minecraft.getInstance().player == null) return;
        PhilosopherGuide.drawHud(graphics, state, Minecraft.getInstance().player.tickCount - stateTick, anchorX, anchorY, slot);
    }
}

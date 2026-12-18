package com.rzy.dealt_force_skills.character;

import com.rzy.dealt_force_skills.network.NetworkHandler;
import com.rzy.dealt_force_skills.network.S2C_SyncCharacterAvailability;
import com.rzy.dealt_force_skills.registry.ModGameRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class CharacterAvailability {
    private static final String TACZ_MOD_ID = "tacz";
    private static final String SAEED_REQUIRES_TACZ_MESSAGE = "message.dealt_force_skills.saeed.requires_tacz";
    private static final String BOSSES_DISABLED_MESSAGE = "message.dealt_force_skills.selection.bosses_disabled";
    private static final String SERVER_BANNED_MESSAGE = "message.dealt_force_skills.selection.server_banned";
    private static final String PLAYER_BANNED_MESSAGE = "message.dealt_force_skills.selection.player_banned";
    private static final String DATA_PACK_DISPLAY_ONLY_MESSAGE =
            "message.dealt_force_skills.selection.data_pack_display_only";
    private static final String PHILOSOPHER_DISABLED_MESSAGE =
            "message.dealt_force_skills.selection.philosopher_disabled";

    private CharacterAvailability() {
    }

    public static boolean canSelect(CharacterDefinition character) {
        return selectionBlockedMessageKey(character).isEmpty();
    }

    public static Optional<String> selectionBlockedMessageKey(CharacterDefinition character) {
        if (character != null && !character.selectable()) {
            return Optional.of(DATA_PACK_DISPLAY_ONLY_MESSAGE);
        }
        if (requiresTacz(character) && !isTaczLoaded()) {
            return Optional.of(SAEED_REQUIRES_TACZ_MESSAGE);
        }
        return Optional.empty();
    }

    public static Optional<String> selectionBlockedMessageKey(ServerPlayer player, CharacterDefinition character) {
        if (character != null
                && ModCharacters.PHILOSOPHER_ID.equals(character.id())
                && !CharacterBanManager.isServerCharacterEnabled(player.getServer(), character.id())) {
            return Optional.of(PHILOSOPHER_DISABLED_MESSAGE);
        }
        if (character != null
                && character.role() == CharacterRole.BOSS
                && !player.level().getGameRules().getBoolean(ModGameRules.DEALT_BOSSES_ENABLE)) {
            return Optional.of(BOSSES_DISABLED_MESSAGE);
        }
        if (character != null) {
            if (CharacterBanManager.isPlayerBanned(player, character.id())) {
                return Optional.of(PLAYER_BANNED_MESSAGE);
            }
            MinecraftServer server = player.getServer();
            if (server != null
                    && CharacterBanManager.isServerBanned(server, character.id())
                    && !CharacterBanManager.isPlayerAllowed(player, character.id())) {
                return Optional.of(SERVER_BANNED_MESSAGE);
            }
        }
        if (character != null && TaskCharacterUnlocks.isLocked(player,character.id())) {
            return Optional.of("message.dealt_force_skills.selection.task_locked");
        }
        return selectionBlockedMessageKey(character);
    }

    public static Map<String, String> unavailableReasons(ServerPlayer player) {
        Map<String, String> reasons = new LinkedHashMap<>();
        for (CharacterDefinition character : CharacterBranchPackManager.currentCharacters()) {
            selectionBlockedMessageKey(player, character)
                    .ifPresent(reasonKey -> {
                        if(reasonKey.equals("message.dealt_force_skills.selection.task_locked")) {
                            String names=com.rzy.dealt_force_skills.department.DepartmentTasks.tracker().definitions().values().stream()
                                    .filter(task->task.reward().unlocks().contains(character.id()))
                                    .map(task->task.department()+" · "+task.title()).collect(java.util.stream.Collectors.joining("、"));
                            reasons.put(character.id(),"task_locked|"+names.substring(0,Math.min(230,names.length())));
                        } else reasons.put(character.id(),reasonKey);
                    });
        }
        return reasons;
    }

    public static void syncToClient(ServerPlayer player) {
        NetworkHandler.sendToPlayer(new S2C_SyncCharacterAvailability(
                unavailableReasons(player),
                selectionBranches(player)), player);
    }

    public static List<CharacterBranch> selectionBranches(ServerPlayer player) {
        boolean philosopherEnabled = player != null
                && CharacterBanManager.isServerCharacterEnabled(player.getServer(), ModCharacters.PHILOSOPHER_ID);
        if (philosopherEnabled) {
            return CharacterBranchPackManager.currentBranches();
        }

        List<CharacterBranch> filtered = new ArrayList<>();
        for (CharacterBranch branch : CharacterBranchPackManager.currentBranches()) {
            List<CharacterDefinition> characters = branch.characters().stream()
                    .filter(character -> !ModCharacters.PHILOSOPHER_ID.equals(character.id()))
                    .toList();
            if (!characters.isEmpty()) {
                filtered.add(new CharacterBranch(branch.id(), branch.name(), branch.nameTranslationKey(), characters));
            }
        }
        return List.copyOf(filtered);
    }

    public static boolean requiresTacz(CharacterDefinition character) {
        return character != null && ModCharacters.SAEED_ID.equals(character.id());
    }

    public static boolean isTaczLoaded() {
        return ModList.get().isLoaded(TACZ_MOD_ID);
    }
}

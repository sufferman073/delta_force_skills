package com.rzy.dealt_force_skills.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record C2S_PhilosopherInput(int action, int direction) {
    public static void encode(C2S_PhilosopherInput msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.action);
        buf.writeByte(msg.direction);
    }

    public static C2S_PhilosopherInput decode(FriendlyByteBuf buf) {
        return new C2S_PhilosopherInput(buf.readVarInt(), buf.readByte());
    }

    public static void handle(C2S_PhilosopherInput msg, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer player = context.get().getSender();
            if (player != null && player.isAlive() && !player.isSpectator())
                com.rzy.dealt_force_skills.character.philosopher.Philosopher.input(player, msg.action, msg.direction);
        });
        context.get().setPacketHandled(true);
    }
}

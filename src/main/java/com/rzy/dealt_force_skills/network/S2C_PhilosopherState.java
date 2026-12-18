package com.rzy.dealt_force_skills.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record S2C_PhilosopherState(CompoundTag data) {
    public static void encode(S2C_PhilosopherState msg, FriendlyByteBuf buf) {
        buf.writeNbt(msg.data);
    }

    public static S2C_PhilosopherState decode(FriendlyByteBuf buf) {
        return new S2C_PhilosopherState(buf.readNbt());
    }

    public static void handle(S2C_PhilosopherState msg, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            if (msg.data != null) com.rzy.dealt_force_skills.client.PhilosopherClient.receive(msg.data);
        });
        context.get().setPacketHandled(true);
    }
}

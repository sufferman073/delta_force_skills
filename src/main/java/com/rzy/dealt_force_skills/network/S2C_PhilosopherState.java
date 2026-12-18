package com.rzy.dealt_force_skills.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record S2C_PhilosopherState(CompoundTag data) implements CustomPacketPayload {
    public static final Type<S2C_PhilosopherState> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "s2c_philosopherstate"));
    public static final StreamCodec<FriendlyByteBuf, S2C_PhilosopherState> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), S2C_PhilosopherState::decode);

    @Override public Type<S2C_PhilosopherState> type() { return TYPE; }

    public static void encode(S2C_PhilosopherState msg, FriendlyByteBuf buf) {
        buf.writeNbt(msg.data);
    }

    public static S2C_PhilosopherState decode(FriendlyByteBuf buf) {
        return new S2C_PhilosopherState(buf.readNbt());
    }

    public static void handle(S2C_PhilosopherState msg, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (msg.data != null) com.rzy.dealt_force_skills.client.PhilosopherClient.receive(msg.data);
        });
    }
}

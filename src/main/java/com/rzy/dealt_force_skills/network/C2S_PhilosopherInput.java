package com.rzy.dealt_force_skills.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record C2S_PhilosopherInput(int action, int direction) implements CustomPacketPayload {
    public static final Type<C2S_PhilosopherInput> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "c2s_philosopherinput"));
    public static final StreamCodec<FriendlyByteBuf, C2S_PhilosopherInput> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), C2S_PhilosopherInput::decode);

    @Override public Type<C2S_PhilosopherInput> type() { return TYPE; }

    public static void encode(C2S_PhilosopherInput msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.action);
        buf.writeByte(msg.direction);
    }

    public static C2S_PhilosopherInput decode(FriendlyByteBuf buf) {
        return new C2S_PhilosopherInput(buf.readVarInt(), buf.readByte());
    }

    public static void handle(C2S_PhilosopherInput msg, IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            if (player != null && player.isAlive() && !player.isSpectator())
                com.rzy.dealt_force_skills.character.philosopher.Philosopher.input(player, msg.action, msg.direction);
        });
    }
}

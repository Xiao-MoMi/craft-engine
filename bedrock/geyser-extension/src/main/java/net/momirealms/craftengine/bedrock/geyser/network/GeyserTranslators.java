package net.momirealms.craftengine.bedrock.geyser.network;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayerManager;
import org.geysermc.geyser.registry.PacketTranslatorRegistry;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;

import java.util.ArrayList;
import java.util.List;

public abstract class GeyserTranslators<P> {
    protected final GeyserPlayerManager players;
    private final PacketTranslatorRegistry<P> registry;
    private final List<InterceptingTranslator<? extends P>> translators = new ArrayList<>();

    GeyserTranslators(GeyserPlayerManager players, PacketTranslatorRegistry<P> registry) {
        this.players = players;
        this.registry = registry;
    }

    @SuppressWarnings("unchecked")
    public final <T extends P> PacketTranslator<T> intercept(Class<T> type, Interceptor<T> interceptor) {
        PacketTranslator<T> original = (PacketTranslator<T>) this.registry.get(type);
        if (original == null) {
            throw new IllegalStateException("Missing Geyser translator for " + type.getName());
        }
        InterceptingTranslator<T> translator = new InterceptingTranslator<>(type, original, this.players, interceptor);
        this.registry.register(type, translator);
        this.translators.add(translator);
        return original;
    }

    public void uninstall() {
        for (InterceptingTranslator<? extends P> translator : this.translators.reversed()) {
            this.registry.get().replace(translator.type, translator, translator.original);
        }
        this.translators.clear();
    }

    @FunctionalInterface
    public interface Interceptor<T> {
        void translate(GeyserPlayer player, T packet, PacketTranslator<T> original);
    }

    private static final class InterceptingTranslator<T> extends PacketTranslator<T> {
        private final Class<T> type;
        private final PacketTranslator<T> original;
        private final GeyserPlayerManager players;
        private final Interceptor<T> interceptor;

        private InterceptingTranslator(Class<T> type, PacketTranslator<T> original, GeyserPlayerManager players, Interceptor<T> interceptor) {
            this.type = type;
            this.original = original;
            this.players = players;
            this.interceptor = interceptor;
        }

        @Override
        public void translate(GeyserSession session, T packet) {
            GeyserPlayer player = this.players.get(session);
            if (player == null || player.isClosed()) {
                this.original.translate(session, packet);
            } else {
                this.interceptor.translate(player, packet, this.original);
            }
        }

        @Override
        public boolean shouldExecuteInEventLoop() {
            return this.original.shouldExecuteInEventLoop();
        }
    }
}

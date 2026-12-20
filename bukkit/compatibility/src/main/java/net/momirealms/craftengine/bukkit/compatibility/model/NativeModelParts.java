package net.momirealms.craftengine.bukkit.compatibility.model;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.momirealms.craftengine.bedrock.network.NativeModelPayload;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class NativeModelParts {
    private final Object2IntOpenHashMap<String> animations = new Object2IntOpenHashMap<>();
    private final Object2IntOpenHashMap<String> replays = new Object2IntOpenHashMap<>();

    void clear() {
        this.animations.clear();
        this.replays.clear();
    }

    public void animate(String name, int mode) {
        this.animations.putIfAbsent(name, mode);
    }

    public void replay(String name, int mode) {
        this.replays.put(name, mode);
    }

    public List<NativeModelPayload.Animation> animations(List<NativeModelPayload.Animation> previous) {
        boolean unchanged = this.animations.size() == previous.size();
        for (int i = 0; i < previous.size(); i++) {
            NativeModelPayload.Animation animation = previous.get(i);
            String name = animation.name();
            int mode = this.animations.getInt(name);
            if (mode != animation.mode()) {
                unchanged = false;
                continue;
            }
            // 多个骨骼可同时重播同一动作。每轮只翻转一次，其他动作变化时保持原位。
            int state = animation.state();
            if (this.replays.getInt(name) == mode) {
                state ^= NativeModelPayload.Animation.REPLAY_BIT;
                unchanged = false;
            }
            if (state != mode) {
                this.animations.put(name, state);
            }
        }
        if (unchanged) {
            return previous;
        }
        List<NativeModelPayload.Animation> result = new ArrayList<>(this.animations.size());
        this.animations.object2IntEntrySet().fastForEach(entry -> result.add(new NativeModelPayload.Animation(entry.getKey(), entry.getIntValue())));
        result.sort(Comparator.comparing(NativeModelPayload.Animation::name));
        return List.copyOf(result);
    }
}

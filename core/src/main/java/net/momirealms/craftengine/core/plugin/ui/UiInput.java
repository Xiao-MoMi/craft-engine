package net.momirealms.craftengine.core.plugin.ui;

public sealed interface UiInput {

    record Click(int stateId, int slot, int button, Action action) implements UiInput {
    }

    record Button(int buttonId) implements UiInput {
    }

    record Rename(String text) implements UiInput {
    }

    enum Action {
        PICKUP, QUICK_MOVE, SWAP, CLONE, THROW, QUICK_CRAFT, PICKUP_ALL
    }
}

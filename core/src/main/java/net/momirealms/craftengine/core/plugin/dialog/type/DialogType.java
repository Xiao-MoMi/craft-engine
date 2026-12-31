package net.momirealms.craftengine.core.plugin.dialog.type;

import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

public sealed interface DialogType permits NoticeType, ConfirmationType, MultiActionType, DialogListType, ServerLinksType {

    static NoticeType notice() {
        return NoticeType.create();
    }

    static NoticeType notice(ActionButton action) {
        return NoticeType.create(action);
    }

    static ConfirmationType confirmation(ActionButton yesButton, ActionButton noButton) {
        return ConfirmationType.create(yesButton, noButton);
    }

    static MultiActionType multiAction(List<ActionButton> actions, @Nullable ActionButton exitAction, int columns) {
        return MultiActionType.create(actions, exitAction, columns);
    }

    static MultiActionType.Builder multiAction(List<ActionButton> actions) {
        return new MultiActionType.Builder(actions);
    }

    static DialogListType dialogList(List<Dialog> dialogs, @Nullable ActionButton exitAction, int columns, int buttonWidth) {
        return DialogListType.create(dialogs, exitAction, columns, buttonWidth);
    }

    static DialogListType.Builder dialogList(List<Dialog> dialogs) {
        return new DialogListType.Builder(List.copyOf(dialogs), List.of());
    }

    static DialogListType dialogListKeys(Collection<Key> keys, @Nullable ActionButton exitAction, int columns, int buttonWidth) {
        return DialogListType.createKeys(keys, exitAction, columns, buttonWidth);
    }

    static DialogListType.Builder dialogListKeys(Collection<Key> keys) {
        return new DialogListType.Builder(List.of(), List.copyOf(keys));
    }

    static ServerLinksType serverLinks() {
        return ServerLinksType.create();
    }

    static ServerLinksType serverLinks(@Nullable ActionButton exitAction, int columns, int buttonWidth) {
        return ServerLinksType.create(exitAction, columns, buttonWidth);
    }

    @ApiStatus.Internal
    boolean hasCallbacks();

    @ApiStatus.Internal
    void write(DialogWriter out, DialogBase base) throws IOException;
}

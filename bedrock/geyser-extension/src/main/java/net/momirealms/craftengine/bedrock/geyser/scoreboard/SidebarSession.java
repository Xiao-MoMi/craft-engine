package net.momirealms.craftengine.bedrock.geyser.scoreboard;

import com.google.common.collect.MapMaker;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphSerializer;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserPacketEvent;
import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.FixedNumberProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.ObjectivePacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.ScorePacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.ScoreReferenceProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.LegacyComponentSerializerProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.MessageTranslatorProxy;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.SidebarCodec;
import org.cloudburstmc.protocol.bedrock.data.ScoreInfo;
import org.cloudburstmc.protocol.bedrock.packet.RemoveObjectivePacket;
import org.cloudburstmc.protocol.bedrock.packet.SetDisplayObjectivePacket;
import org.cloudburstmc.protocol.bedrock.packet.SetScorePacket;
import org.geysermc.geyser.scoreboard.Objective;
import org.geysermc.geyser.scoreboard.ScoreReference;
import org.geysermc.geyser.scoreboard.Scoreboard;
import org.geysermc.geyser.scoreboard.Team;
import org.geysermc.geyser.scoreboard.display.slot.DisplaySlot;
import org.geysermc.geyser.scoreboard.display.slot.SidebarDisplaySlot;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.BlankFormat;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.FixedFormat;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.NumberFormat;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.StyledFormat;
import org.geysermc.mcprotocollib.protocol.data.game.scoreboard.ObjectiveAction;
import org.geysermc.mcprotocollib.protocol.data.game.scoreboard.ScoreboardPosition;
import org.geysermc.mcprotocollib.protocol.data.game.scoreboard.TeamAction;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.*;

import java.util.*;

public final class SidebarSession {
    private final GeyserSession session;
    private final ContainerTitleLayout layout;
    private final SidebarProfiles profiles;
    private final Map<String, Integer> offsets;
    private final Map<String, ObjectiveText> objectives = new HashMap<>();
    private final Map<String, SidebarTeam> teams = new HashMap<>();
    private final Map<Objective, ObjectiveText> activeObjectives = new IdentityHashMap<>();
    private final Map<String, Map<String, String>> titles = new MapMaker().weakKeys().makeMap();
    private String displayed;
    private final Map<Long, ScoreInfo> sent = new HashMap<>();
    private final SidebarRowSnapshot rows = new SidebarRowSnapshot();
    private Scoreboard scoreboard;

    public SidebarSession(GeyserSession session, ContainerTitleLayout layout, SidebarProfiles profiles, Map<String, Integer> offsets) {
        this.session = session;
        this.layout = layout;
        this.profiles = profiles;
        this.offsets = offsets;
    }

    public void translate(ClientboundSetObjectivePacket packet, PacketTranslator<ClientboundSetObjectivePacket> original) {
        this.checkScoreboard();
        String name = packet.getName();
        Objective current = this.scoreboard.getObjective(name);
        boolean accepted = packet.getAction() == ObjectiveAction.ADD ? current == null : current != null;
        if (accepted && packet.getAction() != ObjectiveAction.REMOVE) {
            ObjectiveText text = this.objectives.computeIfAbsent(name, key -> new ObjectiveText());
            Object title = ObjectivePacketProxy.INSTANCE.displayName(packet);
            if (!Objects.equals(text.title, title)) {
                text.title = title;
                text.titleMeasured = false;
            }
            if (current != null) {
                for (DisplaySlot slot : this.scoreboard.getObjectiveSlots().values()) {
                    if (slot instanceof SidebarDisplaySlot && slot.objective() == current) {
                        slot.markNeedsUpdate();
                    }
                }
                if (text.active && !Objects.equals(current.getNumberFormat(), packet.getNumberFormat())) {
                    this.refreshObjective(current, text, packet.getNumberFormat(), true);
                }
            }
        }
        original.translate(this.session, packet);
        if (accepted && packet.getAction() == ObjectiveAction.REMOVE) {
            this.objectives.remove(name);
            this.activeObjectives.remove(current);
        } else if (accepted) {
            this.bindTitle(this.scoreboard.getObjective(name), this.objectives.get(name));
        }
    }

    public void translate(ClientboundSetDisplayObjectivePacket packet, PacketTranslator<ClientboundSetDisplayObjectivePacket> original) {
        this.checkScoreboard();
        boolean sidebar = DisplaySlot.slotCategory(packet.getPosition()) == ScoreboardPosition.SIDEBAR;
        DisplaySlot previous = this.scoreboard.getObjectiveSlots().get(packet.getPosition());
        Objective next = this.scoreboard.getObjective(packet.getName());
        ObjectiveText text = this.objectives.get(packet.getName());
        if (sidebar && next != null && text != null && !text.active) {
            text.active = true;
            this.activeObjectives.put(next, text);
            this.refreshObjective(next, text, next.getNumberFormat(), false);
        }
        original.translate(this.session, packet);
        if (sidebar && next != null && text != null) {
            this.bindTitle(next, text);
        }
        if (previous instanceof SidebarDisplaySlot && previous.objective() != next) {
            Objective removed = previous.objective();
            ObjectiveText old = this.objectives.get(removed.getObjectiveName());
            if (old != null && this.scoreboard.getObjectiveSlots().values().stream().noneMatch(slot -> slot instanceof SidebarDisplaySlot && slot.objective() == removed)) {
                old.active = false;
                this.activeObjectives.remove(removed);
                old.layouts.clear();
                this.refreshObjective(removed, old, removed.getNumberFormat(), false);
            }
        }
    }

    private void bindTitle(Objective objective, ObjectiveText text) {
        if (!text.active) {
            return;
        }
        String locale = this.session.locale();
        if (!text.titleMeasured || !Objects.equals(text.titleLocale, locale)) {
            List<GuiTitlePart> parts = new ArrayList<>();
            text.encodedTitle = null;
            if (this.collect(text.title, 0xffffff, parts)) {
                int profile = this.profiles.match(objective.getObjectiveName(), plain(parts));
                text.encodedTitle = this.encode(parts, profile, null, SidebarCodec.ScoreColumn.plain(""));
            }
            text.titleLocale = locale;
            text.titleMeasured = true;
        }
        String title = text.encodedTitle;
        if (title != null) {
            // Geyser 将槽位 ID 和标题字符串原样交给出站包。弱身份键随槽位和最后一个排队的包一起释放。
            for (DisplaySlot slot : this.scoreboard.getObjectiveSlots().values()) {
                if (slot instanceof SidebarDisplaySlot && slot.objective() == objective) {
                    this.titles.computeIfAbsent(slot.objectiveId(), id -> new MapMaker().weakKeys().makeMap())
                            .put(objective.getDisplayName(), title);
                }
            }
        }
    }

    public void translate(ClientboundSetScorePacket packet, PacketTranslator<ClientboundSetScorePacket> original) {
        this.checkScoreboard();
        ObjectiveText text = this.objectives.get(packet.getObjective());
        if (text != null && !packet.getOwner().startsWith("#")) {
            Object display = ScorePacketProxy.INSTANCE.display(packet);
            text.entries.put(packet.getOwner(), display);
            if (text.active) {
                Objective objective = this.scoreboard.getObjective(packet.getObjective());
                NumberFormat format = packet.getNumberFormat() == null ? objective.getNumberFormat() : packet.getNumberFormat();
                String row = this.row(
                        text,
                        packet.getOwner(),
                        display,
                        this.team(packet.getOwner()),
                        format,
                        packet.getValue()
                );
                if (row != null) {
                    Object component = AdventureComponentProxy.INSTANCE.font(AdventureComponentProxy.INSTANCE.text(row), AdventureKeyProxy.INSTANCE.key(GeyserGlyphSerializer.RESOLVED_FONT));
                    packet = ScorePacketProxy.INSTANCE.withDisplay(packet, component);
                } else if (display == null) {
                    ScoreReference reference = objective.getScores().get(packet.getOwner());
                    if (reference != null && this.rows.isWrapped(reference.displayName())) {
                        ScoreReferenceProxy.INSTANCE.displayName(reference, null);
                        reference.markChanged();
                    }
                }
            }
        }
        original.translate(this.session, packet);
    }

    public void translate(ClientboundResetScorePacket packet, PacketTranslator<ClientboundResetScorePacket> original) {
        this.checkScoreboard();
        if (packet.getObjective() == null) {
            for (ObjectiveText text : this.objectives.values()) {
                text.remove(packet.getOwner());
            }
        } else {
            ObjectiveText text = this.objectives.get(packet.getObjective());
            if (text != null) {
                text.remove(packet.getOwner());
            }
        }
        original.translate(this.session, packet);
    }

    public void translate(ClientboundSetPlayerTeamPacket packet, PacketTranslator<ClientboundSetPlayerTeamPacket> original) {
        this.checkScoreboard();
        String name = packet.getTeamName();
        Team current = this.scoreboard.getTeam(name);
        boolean create = packet.getAction() == TeamAction.CREATE;
        if ((create && current == null) || (!create && current != null)) {
            switch (packet.getAction()) {
                case CREATE, UPDATE -> {
                    SidebarTeam previous = this.teams.get(name);
                    SidebarTeam team = SidebarTeam.from(packet, previous);
                    if (team != previous) {
                        this.teams.put(name, team);
                    }
                    if (!this.activeObjectives.isEmpty()) {
                        this.refreshMembers(create ? Arrays.asList(packet.getPlayers()) : current.entities(), team);
                    }
                }
                case ADD_PLAYER -> this.refreshMembers(Arrays.asList(packet.getPlayers()), this.teams.get(name));
                case REMOVE_PLAYER -> {
                    for (String owner : packet.getPlayers()) {
                        if (this.scoreboard.getTeamFor(owner) == current) {
                            this.refreshMember(owner, null);
                        }
                    }
                }
                case REMOVE -> {
                    this.teams.remove(name);
                    this.refreshMembers(current.entities(), null);
                }
            }
        }
        original.translate(this.session, packet);
    }

    private SidebarTeam team(String owner) {
        Team team = this.scoreboard.getTeamFor(owner);
        return team == null ? null : this.teams.get(team.id());
    }

    private void refreshMembers(Iterable<String> members, SidebarTeam team) {
        for (String owner : members) {
            this.refreshMember(owner, team);
        }
    }

    private void refreshMember(String owner, SidebarTeam team) {
        for (Map.Entry<Objective, ObjectiveText> entry : this.activeObjectives.entrySet()) {
            ObjectiveText text = entry.getValue();
            if (text.entries.containsKey(owner)) {
                Objective objective = entry.getKey();
                this.refresh(text, objective.getScores().get(owner), text.entries.get(owner), team, objective.getNumberFormat());
            }
        }
    }

    private void refreshObjective(Objective objective, ObjectiveText text, NumberFormat format, boolean inheritedOnly) {
        for (Map.Entry<String, Object> entry : text.entries.entrySet()) {
            ScoreReference score = objective.getScores().get(entry.getKey());
            if (score != null && (!inheritedOnly || score.numberFormat() == null)) {
                this.refresh(text, score, entry.getValue(), this.team(entry.getKey()), format);
            }
        }
    }

    private void refresh(ObjectiveText text, ScoreReference score, Object original, SidebarTeam team, NumberFormat inherited) {
        if (score == null) {
            return;
        }
        String name = null;
        if (text.active) {
            NumberFormat format = score.numberFormat() == null ? inherited : score.numberFormat();
            name = this.row(
                    text,
                    score.name(),
                    original,
                    team,
                    format,
                    score.score()
            );
        }
        if (name == null && original != null) {
            name = MessageTranslatorProxy.INSTANCE.convertMessageRaw(original, this.session.locale());
        }
        if (!Objects.equals(name, score.displayName())) {
            ScoreReferenceProxy.INSTANCE.displayName(score, name);
            score.markChanged();
        }
    }

    private String row(
            ObjectiveText objective,
            String owner,
            Object display,
            SidebarTeam team,
            NumberFormat format,
            int value
    ) {
        String locale = this.session.locale();
        SidebarTeam.Text text = team == null ? null : team.text(locale);
        RowLayout layout = objective.layouts.get(owner);
        if (layout == null || !Objects.equals(layout.display, display) || layout.team != text || !Objects.equals(layout.locale, locale)) {
            layout = this.rowLayout(owner, display, text, locale);
            objective.layouts.put(owner, layout);
        }
        if (layout.layers == null) {
            return null;
        }
        if (!layout.encoded || !Objects.equals(layout.format, format) || (layout.number != value && !(format instanceof FixedFormat) && !(format instanceof BlankFormat))) {
            try {
                String encoded = SidebarCodec.encode(0, null, layout.width, this.number(format, value), layout.layers);
                layout.snapshot = this.rows.wrap(encoded, text == null ? 0 : text.prefixLength());
            } catch (UnsupportedOperationException exception) {
                layout.snapshot = null;
            }
            layout.format = format;
            layout.number = value;
            layout.encoded = true;
        }
        return layout.snapshot;
    }

    private RowLayout rowLayout(String owner, Object display, SidebarTeam.Text team, String locale) {
        RowLayout layout = new RowLayout(display, team, locale);
        Object component = display == null ? LegacyComponentSerializerProxy.INSTANCE.deserialize(MessageTranslatorProxy.INSTANCE.bedrockSerializer(), owner) : display;
        List<GuiTitlePart> parts = new ArrayList<>();
        int color = team == null ? 0xffffff : team.color();
        if ((team != null && !this.collect(team.prefix(), color, parts)) || !this.collect(component, color, parts) || (team != null && !this.collect(team.suffix(), color, parts))) {
            return layout;
        }
        try {
            ContainerTitleLayout.MeasuredLayout measured = this.layout.positioned(parts, this.offsets, true);
            layout.width = measured.width();
            layout.layers = ContainerTitleCodec.positionedLayers(measured, false, layer -> GeyserTextParts.serializeLayer(layer, parts, locale));
        } catch (UnsupportedOperationException ignored) {
            // Geyser displays its original row when the layout exceeds the wire limits.
        }
        return layout;
    }

    public synchronized void onDisplay(GeyserPacketEvent<SetDisplayObjectivePacket> event) {
        SetDisplayObjectivePacket packet = event.packet();
        if (!"sidebar".equals(packet.getDisplaySlot())) {
            return;
        }
        if (!packet.getObjectiveId().equals(this.displayed)) {
            this.sent.clear();
            this.displayed = packet.getObjectiveId();
        }
        Map<String, String> versions = this.titles.get(packet.getObjectiveId());
        String nativeName = packet.getDisplayName();
        String name = versions == null ? nativeName : versions.getOrDefault(nativeName, nativeName);
        name = name.replace("%", "%%");
        if (!name.equals(nativeName)) {
            SetDisplayObjectivePacket replacement = packet.clone();
            replacement.setDisplayName(name);
            event.setPacket(replacement);
        }
    }

    public synchronized void onRemove(GeyserPacketEvent<RemoveObjectivePacket> event) {
        String id = event.packet().getObjectiveId();
        if (id.equals(this.displayed)) {
            this.displayed = null;
            this.sent.clear();
        }
    }

    public synchronized void onScores(GeyserPacketEvent<SetScorePacket> event) {
        SetScorePacket packet = event.packet();
        if (packet.getAction() == SetScorePacket.Action.REMOVE) {
            for (ScoreInfo score : packet.getInfos()) {
                this.sent.remove(score.getScoreboardId());
            }
            return;
        }
        List<ScoreInfo> rows = packet.getInfos();
        List<ScoreInfo> rewritten = null;
        SetScorePacket removed = null;
        for (int index = 0; index < rows.size(); index++) {
            ScoreInfo row = rows.get(index);
            String nativeName = row.getName();
            if (nativeName == null) {
                continue;
            }
            boolean visible = row.getObjectiveId().equals(this.displayed);
            String name = this.rows.wireName(nativeName, visible);
            if (!visible && name == nativeName) {
                continue;
            }
            if (!name.equals(nativeName)) {
                if (rewritten == null) {
                    rewritten = new ArrayList<>(rows);
                }
                row = new ScoreInfo(row.getScoreboardId(), row.getObjectiveId(), row.getScore(), name);
                rewritten.set(index, row);
            }
            if (!visible) {
                continue;
            }
            ScoreInfo previous = this.sent.put(row.getScoreboardId(), row);
            if (previous != null && !name.equals(previous.getName())) {
                if (removed == null) {
                    removed = new SetScorePacket();
                    removed.setAction(SetScorePacket.Action.REMOVE);
                }
                removed.getInfos().add(new ScoreInfo(row.getScoreboardId(), row.getObjectiveId(), 0));
            }
        }
        if (removed != null) {
            event.writeBefore(removed);
        }
        if (rewritten != null) {
            SetScorePacket replacement = packet.clone();
            replacement.setInfos(rewritten);
            event.setPacket(replacement);
        }
    }

    private void checkScoreboard() {
        Scoreboard current = this.session.getWorldCache().getScoreboard();
        if (current != this.scoreboard) {
            this.objectives.clear();
            this.activeObjectives.clear();
            this.teams.clear();
            this.scoreboard = current;
        }
    }

    public synchronized void close() {
        this.checkScoreboard();
        if (!this.session.isClosed()) {
            this.restoreActiveRows();
        }
        this.titles.clear();
        this.displayed = null;
        this.sent.clear();
        this.activeObjectives.clear();
        this.objectives.clear();
        this.teams.clear();
    }

    private void restoreActiveRows() {
        for (Map.Entry<String, ObjectiveText> entry : this.objectives.entrySet()) {
            Objective objective = this.scoreboard.getObjective(entry.getKey());
            if (entry.getValue().active && objective != null) {
                entry.getValue().active = false;
                this.refreshObjective(objective, entry.getValue(), objective.getNumberFormat(), false);
            }
        }
    }

    private SidebarCodec.ScoreColumn number(NumberFormat format, int value) {
        if (format instanceof BlankFormat) {
            return SidebarCodec.ScoreColumn.plain("");
        }
        Object component;
        if (format instanceof FixedFormat fixed) {
            component = FixedNumberProxy.INSTANCE.value(fixed);
        } else if (format instanceof StyledFormat styled) {
            component = MessageTranslatorProxy.INSTANCE.componentFromNbtTag(styled.getStyle().toBuilder().putString("text", Integer.toString(value)).build());
        } else {
            return SidebarCodec.ScoreColumn.plain("§r§c" + value);
        }
        String locale = this.session.locale();
        List<GuiTitlePart> parts = new ArrayList<>();
        if (this.collect(component, 0xffffff, parts)) {
            try {
                ContainerTitleLayout.MeasuredLayout score = this.layout.positioned(parts, this.offsets, false);
                if (!score.layers().isEmpty()) {
                    return SidebarCodec.ScoreColumn.positioned(score.width(), ContainerTitleCodec.positionedLayers(score, false,
                            layer -> GeyserTextParts.serializeLayer(layer, parts, locale)));
                }
            } catch (UnsupportedOperationException ignored) {
                // Keep the original formatted score if its layout exceeds the wire limits.
            }
        }
        return SidebarCodec.ScoreColumn.plain(MessageTranslatorProxy.INSTANCE.convertMessage(component, locale));
    }

    private String encode(List<GuiTitlePart> parts, int profile, String order, SidebarCodec.ScoreColumn number) {
        try {
            ContainerTitleLayout.MeasuredLayout measured = this.layout.positioned(parts, this.offsets, true);
            List<String> layers = ContainerTitleCodec.positionedLayers(measured, false,
                    layer -> GeyserTextParts.serializeLayer(layer, parts, this.session.locale()));
            return SidebarCodec.encode(profile, order, measured.width(), number, layers);
        } catch (UnsupportedOperationException exception) {
            return null;
        }
    }

    private boolean collect(Object component, int color, List<GuiTitlePart> parts) {
        return component != null && GeyserTextParts.collectParts(component, "minecraft:default", color, 0, parts, this.session.locale());
    }

    private static String plain(List<GuiTitlePart> parts) {
        StringBuilder result = new StringBuilder();
        for (GuiTitlePart part : parts) {
            result.append(part.text());
        }
        return result.toString();
    }

    public synchronized String describe() {
        this.checkScoreboard();
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, ObjectiveText> entry : this.objectives.entrySet()) {
            result.append(entry.getKey()).append(" = ").append(MessageTranslatorProxy.INSTANCE.convertMessage(entry.getValue().title, this.session.locale())).append('\n');
        }
        return result.isEmpty() ? "No Java objectives received" : result.toString();
    }

    private static final class ObjectiveText {
        private Object title;
        private boolean active;
        private boolean titleMeasured;
        private String titleLocale;
        private String encodedTitle;
        private final Map<String, Object> entries = new HashMap<>();
        private final Map<String, RowLayout> layouts = new HashMap<>();

        private void remove(String owner) {
            this.entries.remove(owner);
            this.layouts.remove(owner);
        }
    }

    private static final class RowLayout {
        private final Object display;
        private final SidebarTeam.Text team;
        private final String locale;
        private int width;
        private List<String> layers;
        private boolean encoded;
        private NumberFormat format;
        private int number;
        private String snapshot;

        private RowLayout(Object display, SidebarTeam.Text team, String locale) {
            this.display = display;
            this.team = team;
            this.locale = locale;
        }
    }
}

package net.momirealms.craftengine.bedrock.geyser.playerlist;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserJavaPackets;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.FixedNumberProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.MessageTranslatorProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.PlayerListEntryProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.TabListPacketProxy;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.PlayerListFrame;
import net.momirealms.craftengine.bedrock.text.PlayerListText;
import org.cloudburstmc.protocol.bedrock.data.ScoreInfo;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveObjectivePacket;
import org.cloudburstmc.protocol.bedrock.packet.SetDisplayObjectivePacket;
import org.cloudburstmc.protocol.bedrock.packet.SetScorePacket;
import org.geysermc.geyser.api.network.AuthType;
import org.geysermc.geyser.entity.type.player.PlayerEntity;
import org.geysermc.geyser.scoreboard.Objective;
import org.geysermc.geyser.scoreboard.ScoreReference;
import org.geysermc.geyser.scoreboard.Scoreboard;
import org.geysermc.geyser.scoreboard.Team;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntry;
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntryAction;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.BlankFormat;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.FixedFormat;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.NumberFormat;
import org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.StyledFormat;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.GameMode;
import org.geysermc.mcprotocollib.protocol.data.game.scoreboard.ScoreType;
import org.geysermc.mcprotocollib.protocol.data.game.scoreboard.ScoreboardPosition;
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundFinishConfigurationPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoRemovePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundTabListPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class JavaPlayerList {
    private static final String SLOT = "ce_tab";
    private static final Comparator<Entry> ORDER = Comparator.comparingInt((Entry entry) -> entry.order).reversed()
            .thenComparing(entry -> entry.spectator)
            .thenComparing(entry -> entry.team == null ? "" : entry.team.id())
            .thenComparing(entry -> entry.name, String.CASE_INSENSITIVE_ORDER);
    private final GeyserPlayer player;
    private final PlayerListFrame frame;
    @Nullable
    private final PlayerListFormatter formatter;
    private final long refreshMillis;
    private final List<Entry> visible = new ArrayList<>();
    private final List<PlayerListFrame.Row> rows = new ArrayList<>();
    private final Long2ObjectOpenHashMap<ScoreInfo> sentHeads = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ScoreInfo> nextHeads = new Long2ObjectOpenHashMap<>();
    private Object headerComponent;
    private Object footerComponent;
    private String bannerLocale;
    private boolean orderDirty;
    private boolean rowsDirty;
    private boolean headsDirty;
    private boolean showingHeads;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private PlayerListText header = PlayerListText.EMPTY;
    private PlayerListText footer = PlayerListText.EMPTY;
    private Objective objective;
    private ScheduledFuture<?> refreshTask;
    private final Set<String> changedTeams = new ObjectOpenHashSet<>();
    private final Set<String> changedScores = new ObjectOpenHashSet<>();
    private boolean allScoresChanged;
    private boolean bannersDirty;
    private PlayerListFrame.Layout previous;
    private List<ScoreInfo> previousHeads = List.of();

    public JavaPlayerList(GeyserPlayer player, FontData.Font font, int refreshTicks, boolean rowBackgrounds, @Nullable GeyserGlyphData glyphs) {
        this.player = player;
        this.frame = new PlayerListFrame(font, rowBackgrounds);
        this.formatter = glyphs != null && rowBackgrounds && glyphs.hasImages() ? new PlayerListFormatter(glyphs) : null;
        this.refreshMillis = refreshTicks * 50L;
    }

    public static void install(GeyserJavaPackets packets) {
        // The header/footer packet has no native Geyser translator.
        packets.onReceive(ClientboundTabListPacket.class, (player, packet) -> player.session().ensureInEventLoop(() -> {
            JavaPlayerList list = player.playerList();
            if (list != null) {
                list.updateBanners(packet);
            }
        }));
        packets.intercept(ClientboundPlayerInfoUpdatePacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            JavaPlayerList list = player.playerList();
            if (list != null) {
                list.update(packet);
            }
        });
        packets.intercept(ClientboundPlayerInfoRemovePacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            JavaPlayerList list = player.playerList();
            if (list != null) {
                for (UUID id : packet.getProfileIds()) {
                    Entry removed = list.entries.remove(id);
                    if (removed != null && removed.listed) {
                        list.reorder();
                    }
                }
            }
        });
        packets.intercept(ClientboundSetDisplayObjectivePacket.class, (player, packet, original) -> {
            JavaPlayerList list = player.playerList();
            if (list != null && packet.getPosition() == ScoreboardPosition.PLAYER_LIST) {
                Objective next = player.session().getWorldCache().getScoreboard().getObjective(packet.getName());
                if (list.objective != next) {
                    list.objective = next;
                    list.scoreChanged(null);
                }
            } else {
                original.translate(player.session(), packet);
            }
        });
        packets.intercept(ClientboundFinishConfigurationPacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            JavaPlayerList list = player.playerList();
            if (list != null) {
                list.entries.clear();
                list.headerComponent = null;
                list.footerComponent = null;
                list.bannerLocale = null;
                list.header = PlayerListText.EMPTY;
                list.footer = PlayerListText.EMPTY;
                if (list.formatter != null) {
                    list.formatter.clear();
                }
                list.objective = null;
                list.clearChanges();
                list.reorder();
            }
        });
        packets.intercept(ClientboundSetPlayerTeamPacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            JavaPlayerList list = player.playerList();
            if (list != null && list.formatter != null) {
                list.formatter.updateTeam(packet);
            }
            if (list != null && !list.orderDirty && list.changedTeams.size() < list.visible.size()) {
                list.changedTeams.add(packet.getTeamName());
                list.queue();
            }
        });
        packets.intercept(ClientboundSetObjectivePacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            refreshObjective(player, packet.getName(), null);
        });
        packets.intercept(ClientboundSetScorePacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            refreshObjective(player, packet.getObjective(), packet.getOwner());
        });
        packets.intercept(ClientboundResetScorePacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            refreshObjective(player, packet.getObjective(), packet.getOwner());
        });
    }

    private static void refreshObjective(GeyserPlayer player, String name, String owner) {
        JavaPlayerList list = player.playerList();
        if (list != null && list.objective != null && (name == null || name.equals(list.objective.getObjectiveName()))) {
            if (player.session().getWorldCache().getScoreboard().getObjective(list.objective.getObjectiveName()) != list.objective) {
                list.objective = null;
                list.scoreChanged(null);
            } else {
                list.scoreChanged(owner);
            }
        }
    }

    private void scoreChanged(String owner) {
        if (this.orderDirty || this.visible.isEmpty() || this.allScoresChanged) {
            return;
        }
        if (owner == null) {
            this.allScoresChanged = true;
        } else {
            this.changedScores.add(owner);
            this.allScoresChanged = this.changedScores.size() == this.visible.size();
        }
        this.queue();
    }

    private void updateScores() {
        for (int i = 0; i < this.visible.size(); i++) {
            Entry entry = this.visible.get(i);
            if (this.allScoresChanged || this.changedScores.contains(entry.name)) {
                PlayerListText score = this.score(entry);
                if (!score.equals(entry.score)) {
                    entry.score = score;
                    this.invalidate(entry);
                }
            }
        }
    }

    private void updateTeams(Scoreboard scoreboard) {
        boolean allTeamsChanged = this.changedTeams.size() == this.visible.size();
        // 可见范围外的玩家也可能因换队而进入列表。
        for (Entry entry : this.entries.values()) {
            if (!entry.listed) {
                continue;
            }
            Team team = scoreboard.getTeamFor(entry.name);
            if (team != entry.team) {
                entry.team = team;
                this.orderDirty = true;
            } else if (!this.orderDirty && entry.shown && entry.display == null && team != null && (allTeamsChanged || this.changedTeams.contains(team.id()))) {
                this.updateName(entry);
            }
        }
    }

    private void updateBanners(ClientboundTabListPacket packet) {
        Object top = TabListPacketProxy.INSTANCE.header(packet);
        Object bottom = TabListPacketProxy.INSTANCE.footer(packet);
        boolean localeChanged = !Objects.equals(this.bannerLocale, this.player.locale());
        this.bannerLocale = this.player.locale();
        if (localeChanged || !Objects.equals(this.headerComponent, top)) {
            this.headerComponent = top;
            PlayerListText header = this.text(top, true, false);
            if (!this.header.equals(header)) {
                this.header = header;
                this.bannersDirty = true;
                this.queue();
            }
        }
        if (localeChanged || !Objects.equals(this.footerComponent, bottom)) {
            this.footerComponent = bottom;
            PlayerListText footer = this.text(bottom, true, false);
            if (!this.footer.equals(footer)) {
                this.footer = footer;
                this.bannersDirty = true;
                this.queue();
            }
        }
    }

    private void update(ClientboundPlayerInfoUpdatePacket packet) {
        Set<PlayerListEntryAction> actions = packet.getActions();
        for (PlayerListEntry change : packet.getEntries()) {
            UUID id = change.getProfileId();
            Entry entry = this.entries.get(id);
            if (entry == null && actions.contains(PlayerListEntryAction.ADD_PLAYER) && change.getProfile() != null) {
                entry = new Entry(id, change.getProfile().getName());
                this.entries.put(id, entry);
            }
            if (entry == null) {
                continue;
            }
            if (actions.contains(PlayerListEntryAction.UPDATE_DISPLAY_NAME)) {
                Object component = PlayerListEntryProxy.INSTANCE.displayName(change);
                if (!Objects.equals(entry.display, component)) {
                    entry.display = component;
                    this.updateName(entry);
                }
            }
            if (actions.contains(PlayerListEntryAction.UPDATE_LATENCY)) {
                int ping = PlayerListFrame.pingIcon(change.getLatency());
                if (entry.ping != ping) {
                    entry.ping = ping;
                    this.invalidate(entry);
                }
            }
            if (actions.contains(PlayerListEntryAction.UPDATE_GAME_MODE)) {
                boolean spectator = change.getGameMode() == GameMode.SPECTATOR;
                if (entry.spectator != spectator) {
                    entry.spectator = spectator;
                    if (entry.listed) {
                        this.reorder();
                    }
                }
            }
            if (actions.contains(PlayerListEntryAction.UPDATE_LIST_ORDER) && entry.order != change.getListOrder()) {
                entry.order = change.getListOrder();
                if (entry.listed) {
                    this.reorder();
                }
            }
            if (actions.contains(PlayerListEntryAction.UPDATE_LISTED) && entry.listed != change.isListed()) {
                entry.listed = change.isListed();
                this.reorder();
            }
            if (entry.shown && actions.contains(PlayerListEntryAction.ADD_PLAYER)) {
                this.headsDirty = true;
                this.queue();
            }
        }
    }

    private void updateName(Entry entry) {
        if (!entry.shown) {
            return;
        }
        PlayerListText name = null;
        if (entry.display != null) {
            name = this.text(entry.display, false, entry.spectator);
        } else if (entry.team != null && this.formatter != null) {
            name = this.formatter.teamName(entry.team.id(), entry.name, entry.spectator, this.player.locale());
        }
        if (name == null) {
            String label = entry.team == null ? entry.name : entry.team.displayName(entry.name);
            name = new PlayerListText(entry.spectator ? "§o" + label : label);
        }
        if (!name.equals(entry.label)) {
            entry.label = name;
            this.invalidate(entry);
        }
    }

    private void invalidate(Entry entry) {
        if (entry.shown) {
            entry.dirty = true;
            this.rowsDirty = true;
            this.queue();
        }
    }

    private void reorder() {
        this.orderDirty = true;
        this.queue();
    }

    private PlayerListText text(Object component, boolean banner, boolean spectator) {
        String locale = this.player.locale();
        if (this.formatter != null) {
            PlayerListText formatted = this.formatter.component(component, banner, spectator, locale);
            if (formatted != null) {
                return formatted;
            }
        }
        String plain = MessageTranslatorProxy.INSTANCE.convertMessage(component, locale);
        return new PlayerListText(spectator ? "§o" + plain : plain);
    }

    private void queue() {
        if (this.refreshTask == null) {
            this.refreshTask = this.player.session().scheduleInEventLoop(this::flush, this.refreshMillis, TimeUnit.MILLISECONDS);
        }
    }

    public void close() {
        if (this.refreshTask != null) {
            this.refreshTask.cancel(false);
            this.refreshTask = null;
        }
    }

    private void clearChanges() {
        this.changedTeams.clear();
        this.changedScores.clear();
        this.allScoresChanged = false;
        this.bannersDirty = false;
        this.headsDirty = false;
    }

    private void flush() {
        if (this.player.isClosed()) {
            return;
        }
        try {
            this.refresh();
        } finally {
            this.refreshTask = null;
        }
    }

    private void refresh() {
        GeyserSession session = this.player.session();
        Scoreboard scoreboard = session.getWorldCache().getScoreboard();
        boolean teamsUpdated = !this.orderDirty && !this.changedTeams.isEmpty();
        if (teamsUpdated) {
            this.updateTeams(scoreboard);
        }
        if (this.orderDirty) {
            for (Entry entry : this.visible) {
                entry.shown = false;
            }
            this.visible.clear();
            for (Entry entry : this.entries.values()) {
                if (entry.listed) {
                    if (!teamsUpdated) {
                        entry.team = scoreboard.getTeamFor(entry.name);
                    }
                    this.visible.add(entry);
                }
            }
            this.visible.sort(ORDER);
            if (this.visible.size() > PlayerListFrame.MAX_PLAYERS) {
                this.visible.subList(PlayerListFrame.MAX_PLAYERS, this.visible.size()).clear();
            }
            for (Entry entry : this.visible) {
                entry.shown = true;
                this.updateName(entry);
                entry.score = this.score(entry);
                entry.dirty = true;
            }
            this.rowsDirty = true;
            this.headsDirty = true;
            this.orderDirty = false;
        } else if (this.allScoresChanged || !this.changedScores.isEmpty()) {
            this.updateScores();
        }
        boolean showHeads = session.remoteServer().authType() == AuthType.ONLINE;
        boolean refreshHeads = showHeads && this.headsDirty;
        boolean changed = this.rowsDirty || this.bannersDirty || refreshHeads || showHeads != this.showingHeads;
        this.clearChanges();
        if (!changed || (this.previous == null && this.visible.isEmpty() && this.header.isEmpty() && this.footer.isEmpty())) {
            return;
        }
        if (this.rowsDirty) {
            this.rows.clear();
            for (Entry entry : this.visible) {
                if (entry.dirty) {
                    entry.row = this.frame.measure(entry.row, entry.label, entry.score, entry.ping);
                    entry.dirty = false;
                }
                this.rows.add(entry.row);
            }
        }
        PlayerListFrame.Layout layout = this.frame.encode(this.header, this.footer, this.rows, this.rowsDirty, showHeads);
        this.rowsDirty = false;
        boolean textChanged = this.previous == null || !layout.text().equals(this.previous.text());
        if (textChanged) {
            if (this.previous != null) {
                RemoveObjectivePacket remove = new RemoveObjectivePacket();
                remove.setObjectiveId(SLOT);
                this.send(remove);
            }
            SetDisplayObjectivePacket display = new SetDisplayObjectivePacket();
            display.setDisplaySlot("list");
            display.setObjectiveId(SLOT);
            display.setDisplayName(layout.text().replace("%", "%%"));
            display.setSortOrder(0);
            display.setCriteria("dummy");
            this.send(display);
        }
        if (showHeads) {
            if (refreshHeads || !this.showingHeads || this.previous == null || !layout.samePositions(this.previous)) {
                this.refreshHeads(session, scoreboard, layout, textChanged);
            } else if (textChanged) {
                this.sendScores(SetScorePacket.Action.SET, this.previousHeads);
            }
        } else if (!this.sentHeads.isEmpty()) {
            this.sentHeads.clear();
            this.previousHeads = List.of();
        }
        this.showingHeads = showHeads;
        this.previous = layout;
    }

    private void refreshHeads(GeyserSession session, Scoreboard scoreboard, PlayerListFrame.Layout layout, boolean reset) {
        this.nextHeads.clear();
        for (int i = 0; i < this.visible.size(); i++) {
            Entry entry = this.visible.get(i);
            PlayerEntity entity = entry.id.equals(session.getPlayerEntity().uuid()) ? session.getPlayerEntity() : session.getEntityCache().getPlayerEntity(entry.id);
            if (entity == null) {
                continue;
            }
            if (entry.scoreId < 0) {
                entry.scoreId = scoreboard.nextDisplayId();
            }
            int position = layout.headPosition(i);
            ScoreInfo head = this.sentHeads.get(entry.scoreId);
            if (head == null || head.getScore() != position || head.getEntityId() != entity.geyserId()) {
                head = new ScoreInfo(entry.scoreId, SLOT, position, ScoreInfo.ScorerType.PLAYER, entity.geyserId());
            }
            this.nextHeads.put(entry.scoreId, head);
        }
        if (!this.nextHeads.equals(this.sentHeads)) {
            if (!reset) {
                // Bedrock requires removing an old player score before assigning its new position.
                this.sendHeadChanges(this.sentHeads, this.nextHeads, SetScorePacket.Action.REMOVE);
                this.sendHeadChanges(this.nextHeads, this.sentHeads, SetScorePacket.Action.SET);
            }
            this.sentHeads.clear();
            this.sentHeads.putAll(this.nextHeads);
            this.previousHeads = List.copyOf(this.sentHeads.values());
        }
        this.nextHeads.clear();
        if (reset) {
            this.sendScores(SetScorePacket.Action.SET, this.previousHeads);
        }
    }

    private void sendHeadChanges(Long2ObjectOpenHashMap<ScoreInfo> source, Long2ObjectOpenHashMap<ScoreInfo> other, SetScorePacket.Action action) {
        List<ScoreInfo> changes = new ArrayList<>();
        for (ScoreInfo head : source.values()) {
            if (other.get(head.getScoreboardId()) != head) {
                changes.add(action == SetScorePacket.Action.REMOVE ? new ScoreInfo(head.getScoreboardId(), SLOT, 0) : head);
            }
        }
        this.sendScores(action, changes);
    }

    private void sendScores(SetScorePacket.Action action, List<ScoreInfo> heads) {
        if (!heads.isEmpty()) {
            SetScorePacket scores = new SetScorePacket();
            scores.setAction(action);
            scores.setInfos(heads);
            this.send(scores);
        }
    }

    private void send(BedrockPacket packet) {
        GeyserSession session = this.player.session();
        if (session.isSentSpawnPacket()) {
            session.sendUpstreamPacket(packet);
        } else {
            session.getUpstream().queuePostStartGamePacket(packet);
        }
    }

    private PlayerListText score(Entry entry) {
        if (entry.spectator || this.objective == null) {
            return PlayerListText.EMPTY;
        }
        ScoreReference reference = this.objective.getScores().get(entry.name);
        if (reference == null) {
            return PlayerListText.EMPTY;
        }
        int value = reference.score();
        if (this.objective.getType() == ScoreType.HEARTS) {
            if (value > 0 && value <= 20) {
                return new PlayerListText("§c" + "♥".repeat(value / 2) + (value % 2 == 0 ? "" : "♡"));
            }
            return new PlayerListText("§c" + (value / 2.0) + "♥");
        }
        NumberFormat format = reference.numberFormat();
        if (format == null) {
            format = this.objective.getNumberFormat();
        }
        if (format instanceof BlankFormat) {
            return PlayerListText.EMPTY;
        }
        if (format instanceof FixedFormat fixed) {
            return this.text(FixedNumberProxy.INSTANCE.value(fixed), false, false);
        }
        if (format instanceof StyledFormat styled) {
            Object component = MessageTranslatorProxy.INSTANCE.componentFromNbtTag(styled.getStyle().toBuilder().putString("text", Integer.toString(value)).build());
            return this.text(component, false, false);
        }
        return new PlayerListText("§e" + value);
    }

    private static final class Entry {
        private final UUID id;
        private final String name;
        private long scoreId = -1;
        private Object display;
        private Team team;
        private boolean listed;
        private boolean shown;
        private boolean dirty;
        private PlayerListText label;
        private PlayerListText score = PlayerListText.EMPTY;
        private PlayerListFrame.Row row;
        private boolean spectator;
        private int order;
        private int ping = 5;

        private Entry(UUID id, String name) {
            this.id = id;
            this.name = name;
        }
    }
}

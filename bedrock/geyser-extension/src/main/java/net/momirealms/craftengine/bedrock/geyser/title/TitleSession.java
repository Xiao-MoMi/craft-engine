package net.momirealms.craftengine.bedrock.geyser.title;

import io.netty.util.concurrent.EventExecutor;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserPacketEvent;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.TitleFrame;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetTitlePacket;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class TitleSession {
    private static final long TICK = TimeUnit.MILLISECONDS.toNanos(50);
    private static final Timings DEFAULT = new Timings(10, 70, 20);
    private static final Timings DISPLAY = new Timings(0, Integer.MAX_VALUE / 50, 0);
    private static final Timings HIDDEN = new Timings(0, 0, 0);
    private final EventExecutor loop;
    private final LongSupplier clock;
    private final boolean hudEnabled;
    private Object actionBarSource;
    private String actionBarLocale;
    private String actionBarText;
    private Timings timings = DEFAULT;
    private TitleFrame.Content title;
    private TitleFrame.Content subtitle = TitleFrame.EMPTY;
    private int titleCapacity;
    private int subtitleCapacity;
    private int lastAlpha = -1;
    private TitleFrame frame;
    private String displayedFrame;
    private long started;
    private long deadline;
    private ScheduledFuture<?> timer;
    private long wakeAt;
    private Consumer<BedrockPacket> sender;
    private boolean hudActive;
    private String hud = "";
    private long jsonDeadline;
    private boolean shortenedTimings;
    private ScheduledFuture<?> restore;

    public TitleSession(EventExecutor loop, boolean hudEnabled) {
        this(loop, System::nanoTime, hudEnabled);
    }

    TitleSession(EventExecutor loop, LongSupplier clock, boolean hudEnabled) {
        this.loop = loop;
        this.clock = clock;
        this.hudEnabled = hudEnabled;
    }

    @Nullable
    String actionBar(GeyserTitle encoder, Object component, String locale) {
        if (component.equals(this.actionBarSource) && locale.equals(this.actionBarLocale)) {
            return this.actionBarText;
        }
        String text = encoder.rewrite(component, locale, 1);
        if (text != null && !GeyserTextParts.isTranslatable(component)) {
            this.actionBarSource = component;
            this.actionBarLocale = locale;
            this.actionBarText = text;
        }
        return text;
    }

    public void onTitle(GeyserPacketEvent<SetTitlePacket> event) {
        SetTitlePacket.Type type = event.packet().getType();
        if (type == SetTitlePacket.Type.ACTIONBAR || type == SetTitlePacket.Type.ACTIONBAR_JSON) {
            return;
        }
        event.setCancelled(this.accept(event.packet(), event::writeBefore, event::deferredWriter));
    }

    void updateHud(String text, Consumer<BedrockPacket> write) {
        this.hud = text;
        if (this.jsonDeadline != 0 && !text.isEmpty()) {
            long remaining = this.jsonDeadline - this.clock.getAsLong();
            if (remaining > 0) {
                // 原生 JSON 标题独占显示通道。帧更新只替换缓存，不延长标题时间。
                if (this.restore == null) {
                    this.restoreAfter(remaining, write);
                }
                return;
            }
            this.jsonDeadline = 0;
        }
        this.cancelRestore();
        if (text.isEmpty()) {
            if (!this.hudActive) {
                return;
            }
            this.hudActive = false;
            if (this.sender != null) {
                write.accept(packet(SetTitlePacket.Type.SUBTITLE, this.displayedFrame));
                write.accept(packet(SetTitlePacket.Type.TITLE, TitleFrame.DISPLAY));
            } else {
                this.clearDisplay(write, SetTitlePacket.Type.CLEAR);
                if (!this.subtitle.layered() && this.subtitle.size() > 0) {
                    write.accept(packet(SetTitlePacket.Type.SUBTITLE, this.subtitle.source()));
                }
            }
            return;
        }
        if (!this.hudActive && this.sender == null) {
            this.shortenedTimings = false;
            // 把正在显示的原生标题移到副标题帧，保留已播放时间和剩余时间。
            long now = this.clock.getAsLong();
            if (this.title != null && now - this.deadline >= 0) {
                this.resetTitle();
            }
            write.accept(DISPLAY.packet());
            if (this.title != null) {
                this.sender = write;
                this.update(now, true, write);
            } else {
                write.accept(packet(SetTitlePacket.Type.SUBTITLE, " "));
            }
        } else if (this.sender != null) {
            // 基岩版收到新 TITLE 会重置当前副标题。复用已编码的标题帧，不重启淡入或延长显示时间。
            write.accept(packet(SetTitlePacket.Type.SUBTITLE, this.displayedFrame));
        }
        this.hudActive = true;
        write.accept(packet(SetTitlePacket.Type.TITLE, text));
    }

    private void reserveJson(long now, Supplier<Consumer<BedrockPacket>> deferred) {
        this.reserveJson(now, this.timings.duration(), deferred);
    }

    private void reserveJson(long now, long duration, Supplier<Consumer<BedrockPacket>> deferred) {
        this.jsonDeadline = now + duration;
        if (!this.hud.isEmpty()) {
            this.restoreAfter(duration, deferred.get());
        }
    }

    private void restoreAfter(long delay, Consumer<BedrockPacket> write) {
        this.cancelRestore();
        this.restore = this.loop.schedule(() -> {
            this.restore = null;
            this.restoreHud(write);
        }, delay, TimeUnit.NANOSECONDS);
    }

    private void cancelRestore() {
        if (this.restore != null) {
            this.restore.cancel(false);
            this.restore = null;
        }
    }

    private void restoreHud(Consumer<BedrockPacket> write) {
        this.jsonDeadline = 0;
        this.updateHud(this.hud, write);
    }

    boolean accept(SetTitlePacket packet, Consumer<BedrockPacket> write, Supplier<Consumer<BedrockPacket>> deferred) {
        long now = this.clock.getAsLong();
        if (this.shortenedTimings && (packet.getType() == SetTitlePacket.Type.TITLE || packet.getType() == SetTitlePacket.Type.TITLE_JSON)) {
            this.shortenedTimings = false;
            write.accept(this.timings.packet());
        }
        if (this.jsonDeadline != 0 && now - this.jsonDeadline >= 0) {
            this.restoreHud(write);
        }
        if (this.title != null && now - this.deadline >= 0) {
            this.finish(write);
        }
        switch (packet.getType()) {
            case TIMES -> {
                this.shortenedTimings = false;
                this.timings = this.timings.update(packet);
                if (this.jsonDeadline != 0) {
                    this.reserveJson(now, deferred);
                } else if (this.title != null) {
                    this.deadline = now + this.timings.duration();
                    if (this.sender != null) {
                        this.update(now, false, write);
                        return true;
                    }
                }
                return this.hudActive;
            }
            case TITLE, SUBTITLE -> {
                if (this.jsonDeadline != 0) {
                    if (!TitleFrame.content(packet.getText()).layered()) {
                        if (packet.getType() == SetTitlePacket.Type.TITLE) {
                            this.reserveJson(now, deferred);
                        }
                        return false;
                    }
                    this.restoreHud(write);
                }
                return this.onText(packet, now, write, deferred);
            }
            case CLEAR, RESET -> {
                if (packet.getType() == SetTitlePacket.Type.RESET) {
                    this.shortenedTimings = false;
                    this.timings = DEFAULT;
                }
                if (this.jsonDeadline != 0) {
                    this.restoreHud(write);
                }
                boolean managed = this.sender != null || this.hudActive;
                this.finish(write, packet.getType());
                return managed;
            }
            case TITLE_JSON, SUBTITLE_JSON -> {
                if (!this.hudEnabled) {
                    this.finish(write);
                } else if (this.jsonDeadline == 0) {
                    return this.beginJson(packet, now, write, deferred);
                } else if (packet.getType() == SetTitlePacket.Type.TITLE_JSON) {
                    this.reserveJson(now, deferred);
                }
                return false;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean beginJson(SetTitlePacket packet, long now, Consumer<BedrockPacket> write, Supplier<Consumer<BedrockPacket>> deferred) {
        // 交还原生标题通道前，保留被 HUD 拦截的另一行普通文本，避免混合 JSON 和普通标题时丢行。
        boolean main = packet.getType() == SetTitlePacket.Type.TITLE_JSON;
        TitleFrame.Content other = main ? this.subtitle : this.title;
        boolean replay = (this.hudActive || this.sender != null) && other != null && !other.layered() && other.size() > 0;
        long duration = !main && replay ? this.deadline - now : this.timings.duration();
        this.suspendDisplay(write);
        this.reserveJson(now, duration, deferred);
        if (!replay) {
            return false;
        }
        if (main) {
            write.accept(packet(SetTitlePacket.Type.SUBTITLE, other.source()));
            return false;
        }
        int remaining = (int) Math.min(Integer.MAX_VALUE, Math.ceilDiv(duration, TICK));
        int fadeOut = Math.min(this.timings.fadeOut, remaining);
        this.shortenedTimings = true;
        write.accept(new Timings(0, remaining - fadeOut, fadeOut).packet());
        write.accept(packet(SetTitlePacket.Type.SUBTITLE_JSON, packet.getText()));
        write.accept(packet(SetTitlePacket.Type.TITLE, other.source()));
        return true;
    }

    private boolean onText(SetTitlePacket packet, long now, Consumer<BedrockPacket> write, Supplier<Consumer<BedrockPacket>> deferred) {
        boolean changed = this.updateText(packet, now);
        if (this.title == null) {
            return this.hudActive || this.subtitle.layered();
        }
        if (this.sender != null) {
            this.update(now, changed, write);
            return true;
        }
        if (!this.hudActive && !this.title.layered() && !this.subtitle.layered()) {
            return false;
        }

        this.sender = deferred.get();
        if (!this.hudActive) {
            write.accept(DISPLAY.packet());
        }
        // Prime the frame before opening the display. A zero-duration title can finish during the update.
        this.update(now, true, write);
        if (this.sender != null && !this.hudActive) {
            write.accept(packet(SetTitlePacket.Type.TITLE, TitleFrame.DISPLAY));
        }
        return true;
    }

    private boolean updateText(SetTitlePacket packet, long now) {
        String text = packet.getText();
        if (packet.getType() == SetTitlePacket.Type.SUBTITLE) {
            if (text.equals(this.subtitle.source())) {
                return false;
            }
            this.subtitle = TitleFrame.content(text);
            return true;
        }

        this.deadline = now + this.timings.duration();
        if (this.title == null) {
            this.started = now;
        } else if (text.equals(this.title.source())) {
            return false;
        }
        this.title = TitleFrame.content(text);
        return true;
    }

    private void update(long now, boolean changed, Consumer<BedrockPacket> write) {
        long remaining = this.deadline - now;
        if (remaining <= 0) {
            this.finish(write);
            return;
        }
        long elapsed = now - this.started;
        long fadeIn = this.timings.fadeIn * TICK;
        long fadeOut = this.timings.fadeOut * TICK;
        int alpha = 255;
        if (elapsed < fadeIn) {
            alpha = (int) (elapsed * 255.0 / fadeIn);
        }
        if (remaining < fadeOut) {
            alpha = Math.min(alpha, (int) (remaining * 255.0 / fadeOut));
        }
        if (changed) {
            if (this.frame == null) {
                this.frame = new TitleFrame();
            }
            this.titleCapacity = Math.max(this.titleCapacity, this.title.size());
            this.subtitleCapacity = Math.max(this.subtitleCapacity, this.subtitle.size());
            this.frame.setContent(this.titleCapacity, this.subtitleCapacity, this.title, this.subtitle);
        }
        if (changed || this.lastAlpha != alpha) {
            this.displayedFrame = this.frame.encode(alpha);
            write.accept(packet(SetTitlePacket.Type.SUBTITLE, this.displayedFrame));
            this.lastAlpha = alpha;
        }
        // Stay asleep while fully opaque. Renewals can reuse an earlier wakeup.
        long delay = elapsed < fadeIn || remaining <= fadeOut ? Math.min(TICK, remaining) : remaining - fadeOut;
        long next = now + delay;
        if (this.timer == null || next - this.wakeAt < 0) {
            if (this.timer != null) {
                this.timer.cancel(false);
            }
            this.wakeAt = next;
            this.timer = this.loop.schedule(this::onTimer, delay, TimeUnit.NANOSECONDS);
        }
    }

    private void onTimer() {
        this.timer = null;
        this.update(this.clock.getAsLong(), false, this.sender);
    }

    private void finish(Consumer<BedrockPacket> write) {
        this.finish(write, SetTitlePacket.Type.CLEAR);
    }

    private void finish(Consumer<BedrockPacket> write, SetTitlePacket.Type clear) {
        if (this.sender != null) {
            if (!this.hudActive) {
                this.clearDisplay(write, clear);
            } else {
                write.accept(packet(SetTitlePacket.Type.SUBTITLE, " "));
            }
        }
        this.resetTitle();
    }

    private void clearDisplay(Consumer<BedrockPacket> write, SetTitlePacket.Type clear) {
        this.shortenedTimings = false;
        if (this.frame != null) {
            write.accept(packet(SetTitlePacket.Type.SUBTITLE, this.frame.encode(0)));
        }
        write.accept(packet(clear, ""));
        // CLEAR can leave the HUD bound to its last visible frame. Publish blank text after it, with no native animation.
        write.accept(HIDDEN.packet());
        write.accept(packet(SetTitlePacket.Type.SUBTITLE, " "));
        write.accept(packet(SetTitlePacket.Type.TITLE, " "));
        write.accept(this.timings.packet());
    }

    void resetDisplay(Consumer<BedrockPacket> write) {
        this.hud = "";
        this.suspendDisplay(write);
    }

    private void suspendDisplay(Consumer<BedrockPacket> write) {
        if (this.hudActive || this.sender != null) {
            this.clearDisplay(write, SetTitlePacket.Type.CLEAR);
        }
        this.stopDisplay();
    }

    public void onDimensionChange(GeyserPacketEvent<?> event) {
        this.suspendDisplay(event::writeBefore);
        if (!this.hud.isEmpty()) {
            // 等切换维度的包先发出，客户端会在处理该包时清空标题。
            this.restoreAfter(TICK, event.deferredWriter());
        }
    }

    public void close() {
        this.hud = "";
        this.stopDisplay();
    }

    private void stopDisplay() {
        this.cancelRestore();
        this.jsonDeadline = 0;
        this.hudActive = false;
        this.resetTitle();
    }

    private void resetTitle() {
        if (this.timer != null) {
            this.timer.cancel(false);
            this.timer = null;
        }
        this.sender = null;
        this.title = null;
        this.subtitle = TitleFrame.EMPTY;
        this.titleCapacity = 0;
        this.subtitleCapacity = 0;
        this.lastAlpha = -1;
        this.frame = null;
        this.displayedFrame = null;
    }

    static SetTitlePacket packet(SetTitlePacket.Type type, String text) {
        SetTitlePacket packet = new SetTitlePacket();
        packet.setType(type);
        packet.setText(text);
        packet.setXuid("");
        packet.setPlatformOnlineId("");
        return packet;
    }

    private record Timings(int fadeIn, int stay, int fadeOut) {
        private Timings update(SetTitlePacket packet) {
            int in = packet.getFadeInTime() < 0 ? this.fadeIn : packet.getFadeInTime();
            int hold = packet.getStayTime() < 0 ? this.stay : packet.getStayTime();
            int out = packet.getFadeOutTime() < 0 ? this.fadeOut : packet.getFadeOutTime();
            return this.fadeIn == in && this.stay == hold && this.fadeOut == out ? this : new Timings(in, hold, out);
        }

        private long duration() {
            return ((long) this.fadeIn + this.stay + this.fadeOut) * TICK;
        }

        private SetTitlePacket packet() {
            SetTitlePacket packet = TitleSession.packet(SetTitlePacket.Type.TIMES, "");
            packet.setFadeInTime(this.fadeIn);
            packet.setStayTime(this.stay);
            packet.setFadeOutTime(this.fadeOut);
            return packet;
        }
    }
}

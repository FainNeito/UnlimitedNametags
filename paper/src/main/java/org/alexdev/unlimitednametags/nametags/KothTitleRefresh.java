package org.alexdev.unlimitednametags.nametags;

import net.kyori.adventure.text.Component;
import org.alexdev.unlimitednametags.UnlimitedNameTags;
import org.alexdev.unlimitednametags.config.NametagDisplayType;
import org.alexdev.unlimitednametags.config.Settings;
import org.alexdev.unlimitednametags.packet.PacketNameTag;
import org.alexdev.unlimitednametags.packet.PaperNametagRow;
import org.alexdev.unlimitednametags.placeholders.PlaceholderManager;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Extra color samples only. The normal refresh owns visibility, attachment, replacements,
 * layout, general placeholder caching and all lifecycle transitions. Never spawns a row.
 */
final class KothTitleRefresh {
    static final int PERIOD = 2;
    static final int OWNER_BUDGET = 16;
    static final int VIEWER_BUDGET = 12;
    private static final double MAX_NEAR_BLOCKS = 24.0;

    private final UnlimitedNameTags plugin;
    private final NameTagManager manager;
    private final Function<Player, Component> frames;
    private final LinkedHashMap<UUID, Watch> queue = new LinkedHashMap<>();
    private boolean closed;
    private boolean warned;

    private static final class Watch {
        final int index;
        final PacketNameTag display;
        final List<UUID> viewers;
        volatile int cursor;

        Watch(int index, PacketNameTag display, List<UUID> viewers, int cursor) {
            this.index = index;
            this.display = display;
            this.viewers = viewers;
            this.cursor = cursor % viewers.size();
        }
    }

    KothTitleRefresh(UnlimitedNameTags plugin, NameTagManager manager, Function<Player, Component> frames) {
        this.plugin = plugin;
        this.manager = manager;
        this.frames = frames;
    }

    static boolean shouldRun(boolean enabled, int baseInterval, boolean folia) {
        return enabled && baseInterval > PERIOD && !folia;
    }

    static boolean matches(Settings.DisplayGroup group) {
        if (group.resolvedDisplayType() != NametagDisplayType.TEXT || group.relationalConditions()
                || (group.when() != null && !group.when().isBlank()) || group.lines().size() != 1) {
            return false;
        }
        final var line = group.lines().getFirst();
        return (line.when() == null || line.when().isBlank()) && PlaceholderManager.EQUIPPED_TITLE.equals(line.text());
    }

    /** Snapshot already spawned viewers at ordinary publication, not on every fast pulse. */
    void observe(int index, PacketNameTag display, Settings.DisplayGroup group, Component normal) {
        if (!matches(group)) return;
        final List<UUID> viewers = normal == null || normal.equals(Component.empty())
                ? List.of() : List.copyOf(display.getViewers());
        final UUID id = display.getOwnerId();
        synchronized (queue) {
            if (closed) return;
            final Watch old = queue.get(id);
            if (viewers.isEmpty()) {
                if (old != null && old.display == display) queue.remove(id);
                return;
            }
            final int cursor = old != null && old.display == display ? old.cursor : 0;
            queue.put(id, new Watch(index, display, viewers, cursor));
        }
    }

    void forget(UUID owner) {
        synchronized (queue) {
            queue.remove(owner);
        }
    }

    void clear() {
        synchronized (queue) {
            queue.clear();
        }
    }

    void close() {
        synchronized (queue) {
            closed = true;
            queue.clear();
        }
    }

    private List<Watch> batch() {
        synchronized (queue) {
            if (closed || queue.isEmpty()) return List.of();
            final List<Watch> selected = new ArrayList<>(Math.min(OWNER_BUDGET, queue.size()));
            final var it = queue.values().iterator();
            while (it.hasNext() && selected.size() < OWNER_BUDGET) {
                selected.add(it.next());
                it.remove();
            }
            for (Watch watch : selected) queue.put(watch.display.getOwnerId(), watch);
            return selected;
        }
    }

    void pulse() {
        if (!plugin.isEnabled() || plugin.getServer().isStopping()) return;
        for (Watch watch : batch()) {
            try {
                if (sample(watch)) continue;
            } catch (RuntimeException unavailable) {
                if (!warned) {
                    warned = true;
                    plugin.getLogger().warning("KOTH title sampling unavailable; retaining ordinary nametag updates.");
                }
            }
            // Missing provider, hidden owner or a different selection: wait for the next ordinary publication.
            synchronized (queue) {
                queue.remove(watch.display.getOwnerId(), watch);
            }
        }
    }

    private boolean stillObserved(Watch watch) {
        synchronized (queue) {
            return !closed && queue.get(watch.display.getOwnerId()) == watch;
        }
    }

    private boolean current(Watch watch, Player owner) {
        final PacketNameTag row = watch.display;
        final UUID id = row.getOwnerId();
        if (!stillObserved(watch)) return false;
        final var rows = manager.getNameTags().get(id);
        if (owner == null || !owner.isOnline() || plugin.getPlayerListener().getPlayer(id) != owner
                || rows == null || watch.index < 0 || watch.index >= rows.size() || rows.get(watch.index) != row
                || row.isRemoved() || !row.isVisible() || !row.isTextDisplay()) return false;
        final var groups = manager.getEffectiveNametag(owner).displayGroups();
        return watch.index < groups.size() && matches(groups.get(watch.index))
                && groups.get(watch.index).equals(row.getDisplayGroup());
    }

    private boolean sample(Watch watch) {
        final PacketNameTag row = watch.display;
        final UUID id = row.getOwnerId();
        final Player owner = plugin.getPlayerListener().getPlayer(id);
        if (!current(watch, owner)) return false;
        if (row.isDeferMetadataFlush()) return true;
        final var culling = plugin.getConfigManager().getSettings().getPerformance().getDistanceRefreshCulling();
        final double near = culling.isEnabled() ? Math.min(MAX_NEAR_BLOCKS, culling.getNearDistance()) : MAX_NEAR_BLOCKS;
        if (!Double.isFinite(near) || near <= 0) return false;
        final List<UUID> eligible = new ArrayList<>();
        for (int count = 0; count < Math.min(VIEWER_BUDGET, watch.viewers.size()); count++) {
            final UUID viewer = watch.viewers.get(watch.cursor);
            watch.cursor = (watch.cursor + 1) % watch.viewers.size();
            final double distance = row.getPlatform().distanceSquaredSameWorld(id, viewer);
            if (distance >= 0 && distance <= near * near && row.canViewerSee(viewer)
                    && !row.getBlocked().contains(viewer)) eligible.add(viewer);
        }
        if (eligible.isEmpty()) return watch.viewers.size() > VIEWER_BUDGET;
        final Component frame = frames.apply(owner);
        if (frame == null || frame.equals(Component.empty()) || !current(watch, owner)) return false;
        for (UUID viewer : eligible) {
            // Check the complete platform gate again (permissions, vanish, tracking, wall and own-pose policy).
            if (!row.getPlatform().isEligibleToShow(id, viewer, row.isVisible(), false)) continue;
            // A previous viewer's refresh callback may have retired this row or closed the loop.
            if (!stillObserved(watch) || row.isRemoved() || !row.isVisible()) return false;
            final boolean sent;
            synchronized (row) {
                sent = !row.isDeferMetadataFlush() && row.canViewerSee(viewer) && !row.getBlocked().contains(viewer)
                        && row.text(viewer, frame) && row.flushViewerMetadata(viewer, false);
            }
            if (sent) ((PaperNametagRow) row).notifyRefreshedForViewer(viewer);
        }
        return true;
    }
}

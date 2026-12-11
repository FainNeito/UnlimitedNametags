package org.alexdev.unlimitednametags.nametags;

import net.kyori.adventure.text.Component;
import org.alexdev.unlimitednametags.UnlimitedNameTags;
import org.alexdev.unlimitednametags.config.ConfigManager;
import org.alexdev.unlimitednametags.config.Settings;
import org.alexdev.unlimitednametags.listeners.PlayerListener;
import org.alexdev.unlimitednametags.packet.PacketNameTag;
import org.alexdev.unlimitednametags.packet.PaperTextPacketNameTag;
import org.alexdev.unlimitednametags.placeholders.PlaceholderManager;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KothTitleRefreshTest {
    private final Settings.DisplayGroup target = group(PlaceholderManager.EQUIPPED_TITLE, null, false);
    private final UnlimitedNameTags plugin = mock(UnlimitedNameTags.class);
    private final PlayerListener players = mock(PlayerListener.class);
    private interface Frames extends java.util.function.Function<Player, Component> { }
    private final Frames placeholders = mock(Frames.class);
    private final NameTagManager tags = mock(NameTagManager.class);
    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<PacketNameTag>> live = new ConcurrentHashMap<>();
    private final KothTitleRefresh loop = new KothTitleRefresh(plugin, tags, placeholders);
    private static final Component FRAME = Component.text("frame");

    private static Settings.DisplayGroup group(String value, String when, boolean relational) {
        return new Settings.DisplayGroup(List.of(new Settings.NametagLine(value, when)), null, 1f, 0f,
                null, relational, null, null, null, null, null, null, null, null, null);
    }

    @BeforeEach void setup() {
        Server server = mock(Server.class);
        ConfigManager config = mock(ConfigManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getConfigManager()).thenReturn(config);
        when(config.getSettings()).thenReturn(new Settings());
        when(plugin.getPlayerListener()).thenReturn(players);
        when(placeholders.apply(any())).thenReturn(FRAME);
        when(tags.getNameTags()).thenReturn(live);
        when(tags.getEffectiveNametag(any(Player.class))).thenReturn(new Settings.NameTag(List.of(target)));
    }

    private PaperTextPacketNameTag attach(int viewers) {
        UUID id = UUID.randomUUID();
        Player owner = mock(Player.class);
        when(owner.getUniqueId()).thenReturn(id);
        when(owner.isOnline()).thenReturn(true);
        when(players.getPlayer(id)).thenReturn(owner);
        var row = mock(PaperTextPacketNameTag.class, RETURNS_DEEP_STUBS);
        live.put(id, new CopyOnWriteArrayList<>(List.of(row)));
        when(row.getOwnerId()).thenReturn(id);
        when(row.isVisible()).thenReturn(true);
        when(row.isTextDisplay()).thenReturn(true);
        when(row.getDisplayGroup()).thenReturn(target);
        Set<UUID> visible = new LinkedHashSet<>();
        for (int i = 0; i < viewers; i++) visible.add(UUID.randomUUID());
        when(row.getViewers()).thenReturn(visible);
        when(row.getBlocked()).thenReturn(Set.of());
        when(row.canViewerSee(any())).thenReturn(true);
        when(row.getPlatform().distanceSquaredSameWorld(eq(id), any())).thenReturn(25.0);
        when(row.getPlatform().isEligibleToShow(eq(id), any(), eq(true), eq(false))).thenReturn(true);
        when(row.text(any(UUID.class), eq(FRAME))).thenReturn(true);
        when(row.flushViewerMetadata(any(), eq(false))).thenReturn(true);
        loop.observe(0, row, target, FRAME);
        return row;
    }

    @Test void offByDefaultAndNeverMatchesStaticMixedOrConditionalRows() {
        assertFalse(new Settings().getBehavior().isFastKothTitles());
        assertEquals(2, KothTitleRefresh.PERIOD);
        assertFalse(KothTitleRefresh.shouldRun(false, 20, false));
        assertFalse(KothTitleRefresh.shouldRun(true, 20, true));
        assertFalse(KothTitleRefresh.shouldRun(true, 2, false));
        assertTrue(KothTitleRefresh.shouldRun(true, 20, false));
        assertTrue(KothTitleRefresh.matches(target));
        assertFalse(KothTitleRefresh.matches(group("%enthusiatags_selected_mm%", null, false)));
        assertFalse(KothTitleRefresh.matches(group("prefix " + PlaceholderManager.EQUIPPED_TITLE, null, false)));
        assertFalse(KothTitleRefresh.matches(group(PlaceholderManager.EQUIPPED_TITLE, "condition", false)));
        assertFalse(KothTitleRefresh.matches(group(PlaceholderManager.EQUIPPED_TITLE, null, true)));
    }

    @Test void oneResolutionAcrossViewersAndNoFlushOnEqualOrForcedText() {
        var row = attach(3);
        loop.pulse();
        verify(placeholders).apply(any());
        verify(row, times(3)).flushViewerMetadata(any(), eq(false));
        verify(row, times(3)).notifyRefreshedForViewer(any());
        when(row.text(any(UUID.class), eq(FRAME))).thenReturn(false);
        loop.pulse();
        verify(row, times(3)).flushViewerMetadata(any(), anyBoolean());
        verify(row, times(3)).notifyRefreshedForViewer(any());
        verify(row, never()).showToViewer(any());
    }

    @Test void appearanceChangesAndDetachedOrDistantViewersCannotReceiveAFrame() {
        var row = attach(5);
        var ids = new ArrayList<>(row.getViewers());
        var bridge = row.getPlatform();
        UUID id = row.getOwnerId();
        when(bridge.distanceSquaredSameWorld(id, ids.get(0))).thenReturn(-1.0);
        when(bridge.distanceSquaredSameWorld(id, ids.get(1))).thenReturn(625.0);
        when(row.canViewerSee(ids.get(2))).thenReturn(false);
        when(row.getBlocked()).thenReturn(Set.of(ids.get(3)));
        when(bridge.isEligibleToShow(id, ids.get(4), true, false)).thenReturn(false);
        loop.pulse();
        verify(row, never()).text(any(UUID.class), any());
        verify(row, never()).flushViewerMetadata(any(), anyBoolean());
    }

    @Test void retiringDuringRefreshCallbackDoesNotPublishToTheRemainingViewers() {
        var row = attach(3);
        doAnswer(call -> {
            loop.forget(row.getOwnerId());
            return null;
        }).when(row).notifyRefreshedForViewer(any());
        loop.pulse();
        loop.pulse();
        verify(row).flushViewerMetadata(any(), eq(false));
        verify(row).notifyRefreshedForViewer(any());
    }

    @Test void removedReplacedHiddenAndReloadedRowsDoNotSurvive() {
        var old = attach(1);
        live.remove(old.getOwnerId());
        var replaced = attach(1);
        live.get(replaced.getOwnerId()).clear();
        var hidden = attach(1);
        when(hidden.isVisible()).thenReturn(false);
        var quit = attach(1);
        loop.forget(quit.getOwnerId());
        loop.pulse();
        verifyNoInteractions(placeholders);
        var pending = attach(1);
        when(placeholders.apply(any())).thenAnswer(call -> {
            loop.close();
            return FRAME;
        });
        loop.pulse();
        verify(pending, never()).text(any(UUID.class), any());
        loop.observe(0, pending, target, FRAME);
        loop.pulse();
        verify(placeholders).apply(any());
    }

    @Test void queueAndViewerBudgetsRotateAndUnselectedOwnersSleepUntilOrdinaryRefresh() {
        for (int i = 0; i < KothTitleRefresh.OWNER_BUDGET; ++i) attach(1);
        var last = attach(KothTitleRefresh.VIEWER_BUDGET + 1);
        loop.pulse();
        verify(placeholders, times(KothTitleRefresh.OWNER_BUDGET)).apply(any());
        verify(last, never()).text(any(UUID.class), any());
        loop.pulse();
        verify(last, times(KothTitleRefresh.VIEWER_BUDGET)).text(any(UUID.class), any());
        UUID tail = new ArrayList<>(last.getViewers()).getLast();
        loop.pulse();
        verify(last).text(tail, FRAME);
        loop.clear();
        var nonKoth = attach(1);
        when(placeholders.apply(any())).thenReturn(null);
        loop.pulse();
        clearInvocations(placeholders);
        loop.pulse();
        verifyNoInteractions(placeholders);
        verify(nonKoth, never()).text(any(UUID.class), any());
    }
}

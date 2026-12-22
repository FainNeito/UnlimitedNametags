package org.alexdev.unlimitednametags.listeners;

import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.util.Vector3f;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NametagHeightTest {
    @Test
    void liftsBedrockAndLegacyJavaOnly() {
        assertFalse(NametagHeight.needsLift(764, false));
        assertFalse(NametagHeight.needsLift(775, false));
        assertTrue(NametagHeight.needsLift(763, false));
        assertTrue(NametagHeight.needsLift(775, true));
        assertTrue(NametagHeight.needsLift(763, true));
    }

    @Test
    void preservesSharedMetadataAcrossViewersAndRefreshes() {
        var initial = new Vector3f(1, 0.45f, 2);
        var translation = new EntityData<>(11, null, initial);
        var scale = new EntityData<>(12, null, initial);
        List<EntityData<?>> fields = List.of(scale, translation);
        for (int i = 0; i < 2; i++) {
            var lifted = NametagHeight.lift(fields);
            assertSame(scale, lifted.get(0));
            assertEquals(new Vector3f(1, 0.9f, 2), lifted.get(1).getValue());
            assertEquals(initial, translation.getValue());
        }
    }

    @Test
    void skipsUpdatesWithoutTranslation() {
        assertNull(NametagHeight.lift(List.of(new EntityData<>(12, null, new Vector3f(1, 1, 1)))));
        assertNull(NametagHeight.lift(List.of(new EntityData<>(11, null, "unrelated"))));
    }
}

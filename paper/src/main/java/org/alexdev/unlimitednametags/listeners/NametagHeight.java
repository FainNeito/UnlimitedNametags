package org.alexdev.unlimitednametags.listeners;

import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.util.Vector3f;
import java.util.ArrayList;
import java.util.List;

final class NametagHeight {
    private NametagHeight() {}

    static boolean needsLift(int protocol, boolean bedrock) {
        return protocol < 764 || bedrock;
    }

    // The source entries may be shared by EntityLib across refreshes and viewers.
    @SuppressWarnings({"rawtypes", "unchecked"})
    static List<EntityData<?>> lift(List<EntityData<?>> entries) {
        for (int i = 0; i < entries.size(); i++) {
            EntityData<?> entry = entries.get(i);
            if (entry.getIndex() != 11 || !(entry.getValue() instanceof Vector3f position)) continue;
            var copy = new ArrayList<>(entries);
            var adjusted = new Vector3f(position.getX(), position.getY() + 0.45f, position.getZ());
            copy.set(i, new EntityData(11, entry.getType(), adjusted));
            return copy;
        }
        return null;
    }
}

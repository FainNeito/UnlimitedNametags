package org.alexdev.unlimitednametags.placeholders;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KothTitleValueTest {
    private static final String ID = "%enthusiatags_selected_id%";

    @Test void requestsExactlyOneSharedFrameOnlyForTheThreeOrdinaryTitles() {
        for (String id : List.of("koth_first_ascent", "koth_contender", "koth_veteran")) {
            var requested = new ArrayList<String>();
            String result = PlaceholderManager.equippedKothLine(key -> {
                requested.add(key);
                return key.equals(ID) ? id : "<#94d5eb>Title";
            });
            assertEquals("<#94d5eb>Title", result);
            assertEquals(List.of(ID, PlaceholderManager.EQUIPPED_TITLE), requested);
        }
    }

    @Test void nonKothUntouchedAndBlankSuppressedAndUnresolvedResultsAreNeverDistributed() {
        for (String id : List.of("", "voter", "koth_sovereign_crown", "koth_other", ID)) {
            assertNull(PlaceholderManager.equippedKothLine(key -> {
                assertEquals(ID, key, "never request a frame for a different tag");
                return id;
            }));
        }
        for (String line : List.of(" ", "%rel_example%", "A\nB", "A\rB", PlaceholderManager.EQUIPPED_TITLE)) {
            assertNull(PlaceholderManager.equippedKothLine(key -> key.equals(ID) ? "koth_veteran" : line));
        }
        assertNull(PlaceholderManager.equippedKothLine(key -> null));
    }
}

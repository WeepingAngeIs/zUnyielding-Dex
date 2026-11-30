package dev.anya.unyieldingdex.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DexDataTest {
    @Test void unsupportedOrUnreceivedProgressIsUnknown() {
        assertEquals(DexData.Progress.UNKNOWN, DexData.Progress.fromNativeName(null));
        assertEquals(DexData.Progress.UNKNOWN, DexData.Progress.fromNativeName("NEW_FUTURE_STATE"));
        assertFalse(DexData.Progress.UNKNOWN.seen());
        assertFalse(DexData.Progress.UNSEEN.seen());
        assertTrue(DexData.Progress.fromNativeName("SEEN").seen());
        assertFalse(DexData.Progress.fromNativeName("SEEN").caught());
        assertTrue(DexData.Progress.fromNativeName("OWNED").seen());
        assertTrue(DexData.Progress.fromNativeName("OWNED").caught());
    }

    @Test void unknownSpawnDataDoesNotPretendThereAreZeroSpawnSources() {
        DexData.SpawnReport report = DexData.SpawnReport.unknown("custom:new_species", "Server does not provide data");
        assertEquals(DexData.Source.UNKNOWN, report.source());
        assertEquals("Server does not provide data", report.note());
        assertFalse(report.truncated());
    }

    @Test void snapshotsCannotChangeWhenRuntimeCollectionsChange() {
        var mutable = new ArrayList<>(List.of("alolan"));
        var form = new DexData.FormEntry("Alolan", mutable, List.of("ice"));
        mutable.clear();
        assertEquals(List.of("alolan"), form.aspects());
        assertThrows(UnsupportedOperationException.class, () -> form.aspects().clear());

        var fields = new LinkedHashMap<String, String>();
        fields.put("Raining", "false");
        var clause = new DexData.ConditionClause("BasicSpawningCondition", fields, false);
        fields.put("Raining", "true");
        assertEquals("false", clause.fields().get("Raining"));
        assertThrows(UnsupportedOperationException.class, () -> clause.fields().clear());
    }
}

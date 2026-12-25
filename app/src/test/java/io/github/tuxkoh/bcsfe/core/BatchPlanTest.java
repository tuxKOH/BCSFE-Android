package io.github.tuxkoh.bcsfe.core;

import static org.junit.Assert.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class BatchPlanTest {
    private byte[] template(String region) throws Exception {
        return SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                Path.of("src/main/assets/new_saves/"+region+".save"))).toBytes();
    }

    @Test public void examplesApplyInOrderAndPreserveOriginal() throws Exception {
        for (String region : new String[]{"tw","jp","en","kr"}) {
            byte[] snapshot = template(region);
            byte[] original = snapshot.clone();
            BatchPlan plan = BatchPlan.parse("2-1 3000\r\n9-3-1-4\n3-1-1-1 true\n3-1-1-1 false\n3-1-1-(3,5,7,9)-2 30");
            assertEquals(5,plan.size());
            SaveDocument doc = SaveDocument.open(plan.prepare(snapshot).toBytes());
            assertEquals(3000,doc.catFood());
            assertFalse(doc.catUnlocked(1));
            for (int id : new int[]{3,5,7,9}) assertEquals(30,doc.catBaseLevel(id));
            assertArrayEquals(original,snapshot);
        }
    }

    @Test public void invalidTargetReportsPhysicalLineAndRollsBack() throws Exception {
        byte[] snapshot=template("tw");
        byte[] original=snapshot.clone();
        BatchPlan plan=BatchPlan.parse("2-1 4000\n\n3-1-1-(1,99999)-2 30");
        assertEquals(3,assertThrows(BatchPlan.Failure.class,() -> plan.prepare(snapshot)).line);
        assertArrayEquals(original,snapshot);
    }

    @Test public void unsupportedOrAmbiguousCommandsAreRejected() {
        for (String bad : new String[]{"","1-4","9-3-1-4 true","2-1","2-1 3 4","2-1 -1","3-1-1-1 30",
                "3-1-1-0 maybe","3-1-1-1-2 61","3-1-1-(1,,2)-2 4","3-1-1-3-4 4","2-1 1\n".repeat(101)})
            assertThrows(bad,BatchPlan.Failure.class,() -> BatchPlan.parse(bad));
    }

    @Test public void nativeZeroAndGroupedOwnershipAreDistinct() throws Exception {
        SaveDocument doc=BatchPlan.parse("3-1-1-0 false\n3－1－1－（2， 4，2）-1 true\n3-1-1-11 true")
                .prepare(template("tw"));
        assertFalse(doc.catUnlocked(0));
        for(int id : new int[]{2,4,11}) assertTrue(doc.catUnlocked(id));
    }

    @Test public void versionIdsCountFromOldestInEachRegion() {
        for (SaveDocument.Region region : SaveDocument.Region.values()) {
            int[] versions=GameVersions.conversionTargets(region);
            assertEquals(140000,GameVersions.conversionById(region,1));
            assertEquals(GameVersions.latestSaveVersion(region),GameVersions.conversionById(region,versions.length));
            for(int i=0;i<versions.length;i++)
                assertEquals(versions[i],GameVersions.conversionById(region,versions.length-i));
            assertThrows(IllegalArgumentException.class,() -> GameVersions.conversionById(region,versions.length+1));
        }
    }

    @Test public void editsSurviveMultipleConversionsAndMixedLineEndings() throws Exception {
        byte[] snapshot=template("tw");
        byte[] original=snapshot.clone();
        BatchPlan plan=BatchPlan.parse("2-1 1234\r1-2-1\r\n1-3-14\n\n7-1-1 4294967295");
        assertEquals(4,plan.size());
        SaveDocument doc=SaveDocument.open(plan.prepare(snapshot).toBytes());
        assertEquals(SaveDocument.Region.EN,doc.region());
        assertEquals(150700,doc.gameVersion());
        assertEquals(1234,doc.catFood());
        assertEquals(4294967295L,doc.rareSeed());
        BatchPlan invalid=BatchPlan.parse("1-2 1\n1-3 999");
        assertEquals(2,assertThrows(BatchPlan.Failure.class,() -> invalid.prepare(snapshot)).line);
        assertArrayEquals(original,snapshot);
    }

    @Test public void selectionsAndCompositeValues() throws Exception {
        BatchPlan plan=BatchPlan.parse("2-5-1-1 20\n3-4-5-1-1 20\n4-1-3 1 0 2\n5-1-1 2");
        SaveDocument doc=SaveDocument.open(plan.prepare(template("tw")).toBytes());
        assertEquals(20,doc.battleItems()[0]);
        assertEquals(20,doc.specialSkillBaseLevel(0));
        assertEquals(2,doc.storyClearTimes(0,0));
        assertEquals(2,doc.gamatotoLevel());
        assertTrue(BatchPlan.parse("3-4-5-1-2 11").hasUpgradeWarning(doc));
    }

    @Test public void noImplicitScalarValuesOrExternalActions() {
        for(String raw:new String[]{"1-1","1-4","6-1","1-2-5","1-3-0","2-1-3","3-1-5-2","7-1-1 4294967296"})
            assertThrows(raw,BatchPlan.Failure.class,() -> BatchPlan.parse(raw));
    }

    @Test public void mapAndOutbreakPathsFollowMenuOrder() throws Exception {
        byte[] snapshot=template("tw");
        SaveDocument doc=BatchPlan.parse("4-6-3-1-1 2 0 0 4\n4-2-4-1-2\n4-2-4-1-1-1")
                .prepare(snapshot);
        assertEquals(4,doc.stageMapClearTimes(SaveDocument.StageMap.BEHEMOTH,2,0,0));
        assertFalse(doc.outbreakCleared(0,0));
        assertTrue(doc.outbreakCleared(0,1));
        doc=BatchPlan.parse("4-6-3-1-3 2\n4-2-4-1-3").prepare(doc.toBytes());
        assertEquals(0,doc.stageMapClearTimes(SaveDocument.StageMap.BEHEMOTH,2,0,0));
        assertFalse(doc.outbreakCleared(0,1));
    }
}

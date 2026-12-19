package io.github.tuxkoh.bcsfe.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModernRegionConversionTest {
    private SaveDocument factory(SaveDocument.Region region) throws Exception {
        return SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                Path.of("src/main/assets/new_saves/" + region.code() + ".save")));
    }

    @Test public void latestRegionalSavesConvertWithoutShiftingProgress() throws Exception {
        for (SaveDocument.Region from : SaveDocument.Region.values()) {
            SaveDocument source = factory(from);
            source.setCatFood(119);
            source.setLegendTickets(2);
            source.setCatfruit(4, 7);
            source.setSpecialSkillBaseLevel(0, 21);
            source.addTalentOrb(12, 3);
            source.setStageMapClearTimes(SaveDocument.StageMap.BEHEMOTH, 2, 0, 0, 4);
            byte[] raw = source.toBytes();
            int end = raw.length - 32;
            byte[] tail = Arrays.copyOfRange(raw, end - 16, end);
            for (SaveDocument.Region to : SaveDocument.Region.values()) {
                if (from == to) continue;
                SaveDocument converted = SaveDocument.open(raw);
                converted.catCount();
                converted.convertRegion(to);
                byte[] written = converted.toBytes();
                SaveDocument reopened = SaveDocument.open(written);
                assertEquals(to, reopened.region());
                int version = source.gameVersion() >= 160000
                        && (from == SaveDocument.Region.JP || to == SaveDocument.Region.JP)
                        ? 150600 : Math.min(source.gameVersion(),GameVersions.latestSaveVersion(to));
                assertEquals(version, reopened.gameVersion());
                assertTrue(reopened.isOfficiallySupportedVersion());
                assertEquals(source.catCount(), reopened.catCount());
                assertEquals(119, reopened.catFood());
                assertEquals(2, reopened.legendTickets());
                assertEquals(21, reopened.specialSkillBaseLevel(0));
                assertEquals(7, reopened.catfruit()[4]);
                assertEquals(3, reopened.talentOrbAmount(0));
                assertEquals(4, reopened.stageMapClearTimes(SaveDocument.StageMap.BEHEMOTH, 2, 0, 0));
                assertArrayEquals(tail, Arrays.copyOfRange(written, written.length - 48, written.length - 32));
                if (version == 150600 && source.gameVersion() >= 160000) {
                    assertThrows(UnsupportedOperationException.class,
                            () -> reopened.convertGameVersion(GameVersions.latestSaveVersion(to)));
                    assertArrayEquals(written, reopened.toBytes());
                }
            }
            assertArrayEquals(raw, source.toBytes());
        }
    }

    @Test public void ambiguousRegionRecordLeavesSourceUnchanged() throws Exception {
        SaveDocument source = factory(SaveDocument.Region.TW);
        byte[] raw = source.toBytes();
        int end = raw.length - 32;
        byte[] malformed = Arrays.copyOf(raw, raw.length + 9);
        System.arraycopy(new byte[]{60, 59, 1, 0, 0, 104, 60, 1, 0}, 0, malformed, end, 9);
        MessageDigest digest = MessageDigest.getInstance("MD5");
        digest.update(SaveDocument.Region.TW.salt().getBytes(StandardCharsets.US_ASCII));
        digest.update(malformed, 0, malformed.length - 32);
        byte[] hash = HexFormat.of().formatHex(digest.digest()).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(hash, 0, malformed, malformed.length - 32, 32);
        SaveDocument document = SaveDocument.open(malformed);
        assertThrows(IllegalStateException.class, () -> document.convertRegion(SaveDocument.Region.EN));
        assertEquals(SaveDocument.Region.TW, document.region());
        assertArrayEquals(malformed, document.toBytes());
    }
}

package io.github.tuxkoh.bcsfe.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModernSaveTailTest {
    private static byte[] template(SaveDocument.Region region) throws Exception {
        return Files.readAllBytes(Path.of("src/main/assets/new_saves/" + region.code() + ".save"));
    }
    private static byte[] rehash(byte[] data, SaveDocument.Region region) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        digest.update(region.salt().getBytes(StandardCharsets.US_ASCII));
        digest.update(data, 0, data.length - 32);
        byte[] hash = HexFormat.of().formatHex(digest.digest()).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(hash, 0, data, data.length - 32, 32);
        return data;
    }
    private static byte[] broken(SaveDocument.Region region) throws Exception {
        byte[] bytes = template(region);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(GameVersions.latestSaveVersion(region));
        return rehash(bytes, region);
    }

    @Test public void defaultsMatchIndependentNativeSerializerFixture() throws Exception {
        byte[] nativeDefault = HexFormat.of().parseHex(new String(Files.readAllBytes(Path.of(
                "src/test/resources/native_tails/jp-16.0.1-default-continuation.hex")),
                StandardCharsets.US_ASCII).replaceAll("\\s", ""));
        assertEquals(695, nativeDefault.length);
        for(int version:new int[]{160000,160001,160002})
            assertArrayEquals(nativeDefault, ModernSaveTail.emptyContinuation(SaveDocument.Region.JP, version));
        byte[] native160003 = HexFormat.of().parseHex(new String(Files.readAllBytes(Path.of(
                "src/test/resources/native_tails/jp-16.0.3-default-continuation.hex")),
                StandardCharsets.US_ASCII).replaceAll("\\s", ""));
        assertEquals(703, native160003.length);
        assertArrayEquals(native160003, ModernSaveTail.emptyContinuation(SaveDocument.Region.JP, 160003));
        assertThrows(IllegalArgumentException.class,()->ModernSaveTail.emptyContinuation(SaveDocument.Region.JP, 160004));
        byte[] twDefault = HexFormat.of().parseHex(new String(Files.readAllBytes(Path.of(
                "src/test/resources/native_tails/tw-15.7.0-default-continuation.hex")),
                StandardCharsets.US_ASCII).replaceAll("\\s", ""));
        assertEquals(191, twDefault.length);
        assertArrayEquals(twDefault, ModernSaveTail.emptyContinuation(SaveDocument.Region.TW, 150700));
        assertArrayEquals(Arrays.copyOf(twDefault, 171), ModernSaveTail.emptyContinuation(SaveDocument.Region.TW, 150600));
        assertArrayEquals(Arrays.copyOf(twDefault, 18), ModernSaveTail.emptyContinuation(SaveDocument.Region.TW, 150500));
        byte[] tw160000 = HexFormat.of().parseHex(new String(Files.readAllBytes(Path.of(
                "src/test/resources/native_tails/tw-16.0.0-default-continuation.hex")),
                StandardCharsets.US_ASCII).replaceAll("\\s", ""));
        assertEquals(694, tw160000.length);
        for (SaveDocument.Region region : new SaveDocument.Region[]{
                SaveDocument.Region.EN, SaveDocument.Region.KR, SaveDocument.Region.TW})
            assertArrayEquals(tw160000, ModernSaveTail.emptyContinuation(region, 160000));
    }

    @Test public void upgradingInternational157PreservesProgressAndAppendsNativeRecord() throws Exception {
        for (SaveDocument.Region region : new SaveDocument.Region[]{
                SaveDocument.Region.EN, SaveDocument.Region.KR, SaveDocument.Region.TW}) {
            SaveDocument save = SaveDocument.open(template(region));
            save.convertGameVersion(150700);
            byte[] source = save.toBytes();
            int end = source.length - 32;
            source[end - 17] = 1; // Nonzero state in the 15.7 record.
            rehash(source, region);
            save = SaveDocument.open(source);
            save.convertGameVersion(160000);
            byte[] upgraded = save.toBytes();
            assertArrayEquals(Arrays.copyOfRange(source, 4, end), Arrays.copyOfRange(upgraded, 4, end));
            assertEquals(31, upgraded.length - source.length);
            assertEquals(160000, ByteBuffer.wrap(upgraded).order(ByteOrder.LITTLE_ENDIAN).getInt(upgraded.length - 36));
            save.convertGameVersion(150700);
            save.convertGameVersion(160000);
            assertArrayEquals(upgraded, save.toBytes());
        }
    }

    @Test public void upgradingNative160001AppendsOnlyNewRecordAndDowngradeRetainsIt() throws Exception {
        SaveDocument baseline = SaveDocument.fromNewSaveTemplate(template(SaveDocument.Region.JP));
        baseline.convertGameVersion(160003);
        byte[] latest = baseline.toBytes();
        byte[] older = Arrays.copyOf(latest, latest.length - 8);
        ByteBuffer.wrap(older).order(ByteOrder.LITTLE_ENDIAN).putInt(160001);
        rehash(older, SaveDocument.Region.JP);
        SaveDocument upgraded = SaveDocument.open(older);
        upgraded.convertGameVersion(160003);
        assertArrayEquals(latest, upgraded.toBytes());
        upgraded.convertGameVersion(160001);
        assertEquals(latest.length, upgraded.toBytes().length);
        upgraded.convertGameVersion(160003);
        assertArrayEquals(latest, upgraded.toBytes());
    }

    @Test public void populated160003RecordIsPreservedAcrossEditsAndConversions() throws Exception {
        SaveDocument baseline = SaveDocument.fromNewSaveTemplate(template(SaveDocument.Region.JP));
        baseline.convertGameVersion(160003);
        byte[] latest = baseline.toBytes();
        // Nonempty lists with a version-like value must not be mistaken for markers.
        byte[] record = HexFormat.of().parseHex("0200007102002a00000001000700000003710200");
        int start = latest.length - 32 - 8;
        byte[] populated = Arrays.copyOf(latest, latest.length + record.length - 8);
        System.arraycopy(record, 0, populated, start, record.length);
        rehash(populated, SaveDocument.Region.JP);
        SaveDocument save = SaveDocument.open(populated);
        assertArrayEquals(populated, save.toBytes());
        save.convertGameVersion(160002);
        save.convertGameVersion(160100);
        save.setCatFood(123);
        byte[] edited = save.toBytes();
        int editedEnd = edited.length - 32;
        assertArrayEquals(record, Arrays.copyOfRange(edited, editedEnd - record.length, editedEnd));
        save.setCatFood(baseline.catFood());
        save.convertGameVersion(160003);
        assertArrayEquals(populated, save.toBytes());
    }

    @Test public void malformed160003RecordRejectsUpgradeBeforeMutation() throws Exception {
        byte[] raw = SaveDocument.fromNewSaveTemplate(template(SaveDocument.Region.JP)).toBytes();
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).putInt(160001);
        raw[raw.length - 32 - 8] = 1; // First list claims a missing int.
        rehash(raw, SaveDocument.Region.JP);
        SaveDocument save = SaveDocument.open(raw);
        assertThrows(UnsupportedOperationException.class, () -> save.convertGameVersion(160003));
        assertArrayEquals(raw, save.toBytes());
    }

    @Test public void jp161ConversionsPreserveNativeFieldAndRepairOldEditorOutput() throws Exception {
        SaveDocument.Region region = SaveDocument.Region.JP;
        SaveDocument save = SaveDocument.fromNewSaveTemplate(template(region));
        byte[] native1611 = save.toBytes();
        var fieldOffset = SaveDocument.class.getDeclaredMethod("version161FieldOffset");
        fieldOffset.setAccessible(true);
        int offset = (int) fieldOffset.invoke(save);
        ByteBuffer.wrap(native1611).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, 90100);
        rehash(native1611, region);

        save = SaveDocument.open(native1611);
        save.convertGameVersion(160100);
        save.convertGameVersion(160101);
        assertArrayEquals(native1611, save.toBytes());

        save.convertGameVersion(160003);
        byte[] legacy = save.toBytes();
        assertEquals(native1611.length - 4, legacy.length);
        assertArrayEquals(Arrays.copyOfRange(native1611, offset + 4, native1611.length - 32),
                Arrays.copyOfRange(legacy, offset, legacy.length - 32));
        ByteBuffer.wrap(legacy).order(ByteOrder.LITTLE_ENDIAN).putInt(160100);
        save = SaveDocument.open(rehash(legacy, region));
        save.convertGameVersion(160101);
        assertArrayEquals(SaveDocument.fromNewSaveTemplate(template(region)).toBytes(), save.toBytes());
    }

    @Test public void importingIsLosslessAndExplicitRepairPreservesEveryExistingByteAndEdit() throws Exception {
        for (SaveDocument.Region region : SaveDocument.Region.values()) {
            byte[] raw = broken(region), original = raw.clone();
            SaveDocument save = SaveDocument.open(raw);
            assertTrue(save.hasIncompleteModernTail());
            assertArrayEquals(raw, save.toBytes());
            save.setCatFood(30000); save.setXp(99999999);
            save.setAkuProgress(10, 7); save.setTalentOrbsAtGrade(4, 1);
            byte[] edited = save.toBytes();
            assertTrue(save.repairIncompleteModernTail());
            byte[] repaired = save.toBytes();
            assertArrayEquals(Arrays.copyOf(edited, edited.length - 32),
                    Arrays.copyOf(repaired, edited.length - 32));
            assertArrayEquals(original, raw);
            assertFalse(save.hasIncompleteModernTail());
            assertFalse(save.repairIncompleteModernTail());
            SaveDocument reopened = SaveDocument.open(repaired);
            assertTrue(reopened.checksumValid());
            assertEquals(30000, reopened.catFood());
            assertEquals(99999999, reopened.xp());
            assertEquals(62, reopened.talentOrbCount());
            assertEquals(7, reopened.akuClearTimes(0, 0, 9));
        }
    }

    @Test public void factoryProducesCompleteRecordsAndLeavesBundledInputUntouched() throws Exception {
        for (SaveDocument.Region region : SaveDocument.Region.values()) {
            byte[] raw = template(region), original = raw.clone();
            SaveDocument save = SaveDocument.fromNewSaveTemplate(raw);
            assertFalse(save.hasIncompleteModernTail());
            assertArrayEquals(original, raw);
            byte[] tail = ModernSaveTail.emptyContinuation(region, save.gameVersion());
            byte[] bytes = save.toBytes();
            assertArrayEquals(tail, Arrays.copyOfRange(bytes, bytes.length - 32 - tail.length, bytes.length - 32));
        }
    }

    @Test public void unrelatedOrPartialTrailerDoesNotTriggerTemplateRepair() throws Exception {
        byte[] raw = broken(SaveDocument.Region.JP);
        raw[raw.length - 32 - 112 + 77] ^= 1;
        rehash(raw, SaveDocument.Region.JP);
        SaveDocument save = SaveDocument.open(raw);
        assertFalse(save.hasIncompleteModernTail());
        assertFalse(save.repairIncompleteModernTail());
        assertArrayEquals(raw, save.toBytes());
    }
}

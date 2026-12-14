package io.github.tuxkoh.bcsfe.core;

import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import static org.junit.Assert.*;

public class TicketLayoutTest {
    @Test public void emptyNativeRefreshTokenKeepsTicketsAndEndlessItemsAccessible() throws Exception {
        SaveDocument.Region region = SaveDocument.Region.JP;
        SaveDocument baseline = SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                Path.of("src/main/assets/new_saves/jp.save")));
        Method tokenField = SaveDocument.class.getDeclaredMethod("passwordRefreshTokenOffset");
        tokenField.setAccessible(true);
        int token = (Integer) tokenField.invoke(baseline);
        byte[] source = baseline.toBytes();
        byte[] empty = new byte[source.length - 40];
        System.arraycopy(source, 0, empty, 0, token);
        System.arraycopy(source, token + 44, empty, token + 4, source.length - token - 44);
        refreshHash(empty, region);

        SaveDocument actual = SaveDocument.open(empty);
        assertEquals("", actual.passwordRefreshToken());
        assertEquals(baseline.legendTickets(), actual.legendTickets());
        assertEquals(baseline.platinumShards(), actual.platinumShards());
        assertEquals(baseline.endlessBattleDurationMinutes(0), actual.endlessBattleDurationMinutes(0), 0);
        assertArrayEquals(empty, actual.toBytes());
        assertThrows(IllegalArgumentException.class, () -> actual.setPasswordRefreshToken("short"));
        assertArrayEquals(empty, actual.toBytes());
        actual.setPasswordRefreshToken(baseline.passwordRefreshToken());
        assertArrayEquals(source, actual.toBytes());
    }

    @Test public void countedStageIdsCanContainAccountAndStageMarkers() throws Exception {
        SaveDocument.Region region = SaveDocument.Region.TW;
        SaveDocument baseline = SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                Path.of("src/main/assets/new_saves/tw.save")));
        Method officerField = SaveDocument.class.getDeclaredMethod("officerPassCatOffset");
        Method tokenField = SaveDocument.class.getDeclaredMethod("passwordRefreshTokenOffset");
        Method legendField = SaveDocument.class.getDeclaredMethod("legendTicketOffset");
        Method shardField = SaveDocument.class.getDeclaredMethod("platinumShardOffset");
        for (Method field : new Method[]{officerField, tokenField, legendField, shardField})
            field.setAccessible(true);
        byte[] source = baseline.toBytes();
        int stageCount = (Integer) officerField.invoke(baseline) + 14;
        int stageEnd = stageCount + 4 + readInt(source, stageCount) * 4;
        assertEquals(80300, readInt(source, stageCount - 4));
        assertEquals(80500, readInt(source, stageEnd));
        int token = (Integer) tokenField.invoke(baseline);
        int legend = (Integer) legendField.invoke(baseline);
        int names = legend - 4;
        while (readInt(source, names) != 90900) names--;
        int accountEnd = (Integer) shardField.invoke(baseline) + 9;
        int accountBytes = accountEnd - names;
        int nestedStageBytes = stageEnd + 4 - (stageCount - 21);
        int extra = 4 * ((nestedStageBytes + 2 * accountBytes + 3) / 4);
        byte[] expanded = new byte[source.length + extra];
        System.arraycopy(source, 0, expanded, 0, stageEnd);
        System.arraycopy(source, stageCount - 21, expanded, stageEnd, nestedStageBytes);
        System.arraycopy(source, names, expanded, stageEnd + nestedStageBytes, accountBytes);
        System.arraycopy(source, names, expanded, stageEnd + nestedStageBytes + accountBytes, accountBytes);
        System.arraycopy(source, stageEnd, expanded, stageEnd + extra, source.length - stageEnd);
        putInt(expanded, stageCount, readInt(source, stageCount) + extra / 4);
        refreshHash(expanded, region);

        SaveDocument actual = SaveDocument.openForUpload(expanded, region);
        assertEquals(baseline.legendTickets(), actual.legendTickets());
        assertEquals(baseline.platinumShards(), actual.platinumShards());
        String replacement = "0123456789012345678901234567890123456789";
        actual.setPasswordRefreshToken(replacement);
        actual.setLegendTickets(2);
        byte[] expected = expanded.clone();
        System.arraycopy(replacement.getBytes(StandardCharsets.US_ASCII), 0, expected, token + extra + 4, 40);
        putInt(expected, legend + extra, 2);
        refreshHash(expected, region);
        assertArrayEquals(expected, actual.toBytes());

        // A missing list terminator cannot authorize ignoring either record.
        putInt(expanded, stageEnd + extra, 0);
        refreshHash(expanded, region);
        SaveDocument malformed = SaveDocument.openForUpload(expanded, region);
        assertThrows(IllegalStateException.class, () -> malformed.setPasswordRefreshToken(replacement));
        assertArrayEquals(expanded, malformed.toBytes());
    }

    @Test public void opaqueLineupNameContainingCompleteAccountRecordsDoesNotHideRealToken() throws Exception {
        for(SaveDocument.Region region:SaveDocument.Region.values()){
            SaveDocument baseline=SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                    Path.of("src/main/assets/new_saves/"+region.code()+".save")));
            baseline.setLegendTickets(1);
            Method legendField=SaveDocument.class.getDeclaredMethod("legendTicketOffset");legendField.setAccessible(true);
            Method tokenField=SaveDocument.class.getDeclaredMethod("passwordRefreshTokenOffset");tokenField.setAccessible(true);
            Method shardField=SaveDocument.class.getDeclaredMethod("platinumShardOffset");shardField.setAccessible(true);
            int legend=(Integer)legendField.invoke(baseline),token=(Integer)tokenField.invoke(baseline);
            byte[] source=baseline.toBytes();
            int names=legend-4;
            while(names>=0&&readInt(source,names)!=90900)names--;
            assertTrue(names>=0);
            int first=names+5;
            assertEquals(0,readInt(source,first));
            int end=(Integer)shardField.invoke(baseline)+9;
            byte[] embedded=java.util.Arrays.copyOfRange(source,names,end);
            byte[] payload=new byte[embedded.length+4096];
            java.util.Arrays.fill(payload,(byte)0xff); // Native strings can contain arbitrary bytes.
            System.arraycopy(embedded,0,payload,2048,embedded.length);
            byte[] nested=new byte[source.length+payload.length];
            System.arraycopy(source,0,nested,0,first+4);
            putInt(nested,first,payload.length);
            System.arraycopy(payload,0,nested,first+4,payload.length);
            System.arraycopy(source,first+4,nested,first+4+payload.length,source.length-first-4);
            refreshHash(nested,region);
            SaveDocument actual=SaveDocument.open(nested);
            assertArrayEquals(nested,actual.toBytes());
            assertEquals(baseline.passwordRefreshToken(),actual.passwordRefreshToken());
            assertEquals(1,actual.legendTickets());
            assertEquals(baseline.platinumShards(),actual.platinumShards());
            String replacement="0123456789012345678901234567890123456789";
            actual.setPasswordRefreshToken(replacement);actual.setLegendTickets(2);
            byte[] expected=nested.clone();
            System.arraycopy(replacement.getBytes(StandardCharsets.US_ASCII),0,expected,token+payload.length+4,40);
            putInt(expected,legend+payload.length,2);refreshHash(expected,region);
            assertArrayEquals(expected,actual.toBytes());
            // Keep scrubbed fixtures for an independent, offline upload test.
            Path fixture=Path.of("build/opaque-name-regression/"+region.code()+".save");
            Files.createDirectories(fixture.getParent());Files.write(fixture,nested);
        }
    }

    @Test public void versionValueInsideAccountListResolvesOneTokenAndTheRealLegendField() throws Exception {
        for(SaveDocument.Region region:SaveDocument.Region.values()){
            SaveDocument baseline=SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                    Path.of("src/main/assets/new_saves/"+region.code()+".save")));
            baseline.setLegendTickets(1);
            Method legendField=SaveDocument.class.getDeclaredMethod("legendTicketOffset");legendField.setAccessible(true);
            Method tokenField=SaveDocument.class.getDeclaredMethod("passwordRefreshTokenOffset");tokenField.setAccessible(true);
            int legend=(Integer)legendField.invoke(baseline),token=(Integer)tokenField.invoke(baseline);
            byte[] source=baseline.toBytes();int count=source[legend+4]&255,extra=(2-count)*5;
            byte[] repeated=new byte[source.length+extra];
            System.arraycopy(source,0,repeated,0,legend+4);repeated[legend+4]=2;
            repeated[legend+5]=1;putInt(repeated,legend+6,91000);
            repeated[legend+10]=2;putInt(repeated,legend+11,0);
            System.arraycopy(source,legend+5+count*5,repeated,legend+15,source.length-legend-5-count*5);
            refreshHash(repeated,region);
            SaveDocument actual=SaveDocument.open(repeated);
            assertEquals(1,actual.legendTickets());
            actual.setLegendTickets(2);
            actual.setPasswordRefreshToken("0123456789012345678901234567890123456789");
            byte[] expected=repeated.clone();putInt(expected,legend,2);
            System.arraycopy("0123456789012345678901234567890123456789".getBytes(StandardCharsets.US_ASCII),0,
                    expected,token+extra+4,40);refreshHash(expected,region);
            assertArrayEquals(expected,actual.toBytes());
        }
    }

    @Test public void platinumTicketsWalkAllNestedPurchaseRecords() throws Exception {
        for(SaveDocument.Region region:SaveDocument.Region.values()){
            byte[] source=SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                    Path.of("src/main/assets/new_saves/"+region.code()+".save"))).toBytes();
            SaveDocument baseline=SaveDocument.open(source);
            Method skinField=SaveDocument.class.getDeclaredMethod("gamatotoSkinOffset");skinField.setAccessible(true);
            int skin=(Integer)skinField.invoke(baseline),purchases=skin-8;
            assertEquals(0,readInt(source,purchases));
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            writeInt(out,3);
            writeInt(out,54);writeInt(out,2);
            writePurchase(out,"pack.ordinary",true);writePurchase(out,"礼包/パック",false);
            writeInt(out,123456);writeInt(out,0);
            writeInt(out,987654);writeInt(out,1);
            writePurchase(out,String.join("",java.util.Collections.nCopies(1024,"x")),true);
            byte[] records=out.toByteArray(),expanded=new byte[source.length+records.length-4];
            System.arraycopy(source,0,expanded,0,purchases);
            System.arraycopy(records,0,expanded,purchases,records.length);
            System.arraycopy(source,purchases+4,expanded,purchases+records.length,source.length-purchases-4);
            refreshHash(expanded,region);
            SaveDocument actual=SaveDocument.open(expanded);
            assertEquals(baseline.platinumTickets(),actual.platinumTickets());
            assertArrayEquals(expanded,actual.toBytes());
            actual.setPlatinumTickets(6);
            byte[] expected=expanded.clone();putInt(expected,skin+records.length,6);refreshHash(expected,region);
            assertArrayEquals(expected,actual.toBytes());
            assertEquals(6,SaveDocument.open(actual.toBytes()).platinumTickets());
            // Reject malformed nested strings before writing anything.
            putInt(expanded,purchases+12,Integer.MAX_VALUE);refreshHash(expanded,region);
            SaveDocument broken=SaveDocument.open(expanded);
            assertThrows(UnsupportedOperationException.class,()->broken.setPlatinumTickets(1));
            assertArrayEquals(expanded,broken.toBytes());
        }
    }

    private static void writeInt(java.io.ByteArrayOutputStream out,int value) {
        for(int i=0;i<4;i++)out.write(value>>>(i*8));
    }
    private static void writePurchase(java.io.ByteArrayOutputStream out,String name,boolean purchased) {
        byte[] key=name.getBytes(StandardCharsets.UTF_8);writeInt(out,key.length);
        out.write(key,0,key.length);out.write(purchased?1:0);
    }

    /** A valid upstream variable new_dialogs_2 list can resemble gatya_seen. */
    @Test public void ticketReadsDoNotSelectAFalseCatCountInVariableDialogs() throws Exception {
        for(SaveDocument.Region region:SaveDocument.Region.values()){
          for(boolean latest:new boolean[]{false,true}){
           for(int hashLength:new int[]{0,32}){
            byte[] source=Files.readAllBytes(Path.of("src/main/assets/new_saves/"+region.code()+".save"));
            if(latest)source=SaveDocument.fromNewSaveTemplate(source).toBytes();
            SaveDocument baseline=SaveDocument.open(source);
            Method method=SaveDocument.class.getDeclaredMethod("newDialogs2Offset");method.setAccessible(true);
            int header=(Integer)method.invoke(baseline),oldCount=readInt(source,header),count=1200;
            byte[] shifted=new byte[source.length+(count-oldCount)*4];
            System.arraycopy(source,0,shifted,0,header+4);
            System.arraycopy(source,header+4+oldCount*4,shifted,header+4+count*4,source.length-header-4-oldCount*4);
            putInt(shifted,header,count);
            putInt(shifted,header+4,-1);putInt(shifted,header+8,-1);
            putInt(shifted,header+12,baseline.catCount());
            if(hashLength>0){
                int hashOffset=header+4+count*4+88+(region==SaveDocument.Region.JP?7:8)
                        +24+200+(region==SaveDocument.Region.JP?0:1)+24+24;
                int oldLength=readInt(shifted,hashOffset);
                byte[] withHash=new byte[shifted.length+hashLength-oldLength];
                System.arraycopy(shifted,0,withHash,0,hashOffset+4);
                java.util.Arrays.fill(withHash,hashOffset+4,hashOffset+4+hashLength,(byte)'0');
                System.arraycopy(shifted,hashOffset+4+oldLength,withHash,hashOffset+4+hashLength,
                        shifted.length-hashOffset-4-oldLength);
                putInt(withHash,hashOffset,hashLength);shifted=withHash;
            }
            refreshHash(shifted,region);
            SaveDocument actual=SaveDocument.open(shifted);
            assertEquals(region+" normal",baseline.normalTickets(),actual.normalTickets());
            assertEquals(region+" rare",baseline.rareTickets(),actual.rareTickets());
            actual.setNormalTickets(12);actual.setRareTickets(34);
            assertEquals(-1,readInt(actual.toBytes(),header+4));
            assertEquals(-1,readInt(actual.toBytes(),header+8));
            SaveDocument reopened=SaveDocument.open(actual.toBytes());
            assertEquals(12,reopened.normalTickets());assertEquals(34,reopened.rareTickets());
            assertTrue(reopened.checksumValid());
           }
          }
        }
    }

    @Test public void platinumShardsIgnoreTheEarlierEnRegionMarkerAndPreserveOtherBytes()throws Exception{
        for(SaveDocument.Region region:SaveDocument.Region.values()){
            byte[] source=Files.readAllBytes(Path.of("src/main/assets/new_saves/"+region.code()+".save"));
            SaveDocument document=SaveDocument.fromNewSaveTemplate(source);
            byte[] before=document.toBytes();
            assertEquals(region+" shards",0,document.platinumShards());
            Method method=SaveDocument.class.getDeclaredMethod("platinumShardOffset");method.setAccessible(true);
            int offset=(Integer)method.invoke(document);
            document.setPlatinumShards(8);byte[] edited=document.toBytes();
            for(int i=0;i<before.length-32;i++){
                if(i>=offset&&i<offset+4)continue;
                assertEquals("Unexpected shard edit at "+i,before[i],edited[i]);
            }
            SaveDocument reopened=SaveDocument.open(edited);
            assertEquals(8,reopened.platinumShards());assertTrue(reopened.checksumValid());

            // A broken real suffix must not fall back to the EN marker.
            edited[offset+5]^=1;refreshHash(edited,region);
            SaveDocument broken=SaveDocument.open(edited);byte[] unchanged=broken.toBytes();
            assertThrows(UnsupportedOperationException.class,()->broken.setPlatinumShards(1));
            assertArrayEquals(unchanged,broken.toBytes());
        }
    }

    @Test public void accountTokenSurvivesLargeValidLaterTables() throws Exception {
        for (SaveDocument.Region region : SaveDocument.Region.values()) {
          for (boolean latest : new boolean[]{false,true}) {
            byte[] source=Files.readAllBytes(Path.of("src/main/assets/new_saves/"+region.code()+".save"));
            if(latest)source=SaveDocument.fromNewSaveTemplate(source).toBytes();
            else {
                SaveDocument versioned=SaveDocument.open(source);
                versioned.convertGameVersion(150600);
                source=versioned.toBytes();
            }
            SaveDocument baseline=SaveDocument.open(source);
            Method field=SaveDocument.class.getDeclaredMethod("passwordRefreshTokenOffset");
            field.setAccessible(true);
            int token=(Integer)field.invoke(baseline), marker=token+67;
            while (marker<source.length-36 && readInt(source,marker)!=100900) marker++;
            assertTrue("Missing upstream 10.9 block",marker<source.length-36);
            // Upstream: ushdd and ushdd2 are ushort-counted maps of
            // (ushort, double), followed by ub18 and marker 100900.
            // Each bundled template has one entry in each of these maps.
            int start=marker-25;
            java.nio.ByteBuffer original=java.nio.ByteBuffer.wrap(source)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN);
            assertEquals(1,original.getShort(start));
            assertEquals(1,original.getShort(start+12));
            int count=6000, extra=(count-1)*10*2;
            byte[] expanded=new byte[source.length+extra];
            System.arraycopy(source,0,expanded,0,start);
            java.nio.ByteBuffer table=java.nio.ByteBuffer.wrap(expanded)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN);
            table.position(start);
            for (int map=0;map<2;map++) {
                table.putShort((short)count);
                for (int i=0;i<count;i++) table.putShort((short)i).putDouble(0);
            }
            System.arraycopy(source,start+24,expanded,table.position(),source.length-start-24);
            refreshHash(expanded,region);
            // Scrubbed artifacts for independent upstream serializer checks.
            Path fixture=Path.of("build/upload-regression/"+region.code()+"-"+(latest?"latest":"150600")+".save");
            Files.createDirectories(fixture.getParent());Files.write(fixture,expanded);
            assertTrue(expanded.length-token>100000);
            SaveDocument actual=SaveDocument.openForUpload(expanded,region);
            assertEquals(baseline.passwordRefreshToken(),actual.passwordRefreshToken());
            assertEquals(baseline.legendTickets(),actual.legendTickets());
            assertEquals(baseline.platinumShards(),actual.platinumShards());
            assertArrayEquals(expanded,actual.toBytes());
            String replacement="0123456789012345678901234567890123456789";
            actual.setPasswordRefreshToken(replacement);
            byte[] edited=actual.toBytes();
            for(int i=0;i<expanded.length-32;i++) {
                if(i>=token+4 && i<token+44) continue;
                assertEquals("Unexpected account edit at "+i,expanded[i],edited[i]);
            }
            SaveDocument reopened=SaveDocument.open(edited);
            assertEquals(replacement,reopened.passwordRefreshToken());
            assertTrue(reopened.checksumValid());
          }
        }
    }

    @Test public void ambiguousAccountRecordsCannotModifySaveBytes() throws Exception {
        checkAccountRecordDecoys(true);
    }

    @Test public void shortAccountLookalikeInDialogsDoesNotHideRealToken() throws Exception {
        checkAccountRecordDecoys(false);
    }

    private void checkAccountRecordDecoys(boolean complete) throws Exception {
        for(SaveDocument.Region region:SaveDocument.Region.values()) {
            byte[] source=Files.readAllBytes(Path.of("src/main/assets/new_saves/"+region.code()+".save"));
            SaveDocument baseline=SaveDocument.open(source);
            Method tokenField=SaveDocument.class.getDeclaredMethod("passwordRefreshTokenOffset");
            Method legendField=SaveDocument.class.getDeclaredMethod("legendTicketOffset");
            Method dialogsField=SaveDocument.class.getDeclaredMethod("newDialogs2Offset");
            tokenField.setAccessible(true);legendField.setAccessible(true);dialogsField.setAccessible(true);
            int token=(Integer)tokenField.invoke(baseline);
            int marker=(Integer)legendField.invoke(baseline)-4;
            int header=(Integer)dialogsField.invoke(baseline),oldCount=readInt(source,header);
            Method shardField=SaveDocument.class.getDeclaredMethod("platinumShardOffset");
            shardField.setAccessible(true);
            int copyEnd=complete?(Integer)shardField.invoke(baseline)+9:token+75;
            int insert=header+4+oldCount*4,copyLength=copyEnd-marker;
            int extra=(copyLength+3)/4*4;
            byte[] ambiguous=new byte[source.length+extra];
            System.arraycopy(source,0,ambiguous,0,insert);
            System.arraycopy(source,insert,ambiguous,insert+extra,source.length-insert);
            putInt(ambiguous,header,oldCount+extra/4);
            // Dialog values are arbitrary ints and can mimic even a complete
            // version-delimited account record. Never pick one arbitrarily.
            System.arraycopy(source,marker,ambiguous,insert,copyLength);
            refreshHash(ambiguous,region);
            SaveDocument actual=SaveDocument.openForUpload(ambiguous,region);
            String replacement="0123456789012345678901234567890123456789";
            if(complete){
                IllegalStateException error=assertThrows(IllegalStateException.class,
                        ()->actual.setPasswordRefreshToken(replacement));
                assertTrue(error.getMessage().contains("Ambiguous"));
                assertArrayEquals(ambiguous,actual.toBytes());
            }else{
                assertEquals(baseline.passwordRefreshToken(),actual.passwordRefreshToken());
                assertEquals(baseline.legendTickets(),actual.legendTickets());
                actual.setPasswordRefreshToken(replacement);
                byte[] expected=ambiguous.clone();
                System.arraycopy(replacement.getBytes(StandardCharsets.US_ASCII),0,expected,token+extra+4,40);
                refreshHash(expected,region);
                assertArrayEquals(expected,actual.toBytes());
            }
        }
    }

    private static int readInt(byte[] bytes,int p){return java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(p);}
    private static void putInt(byte[] bytes,int p,int value){java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(p,value);}
    private static void refreshHash(byte[] source,SaveDocument.Region region)throws Exception{
        MessageDigest md5=MessageDigest.getInstance("MD5");md5.update(("battlecats"+(region==SaveDocument.Region.JP?"":region.code())).getBytes(StandardCharsets.US_ASCII));
        md5.update(source,0,source.length-32);byte[] hash=java.util.HexFormat.of().formatHex(md5.digest()).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(hash,0,source,source.length-32,32);
    }
}

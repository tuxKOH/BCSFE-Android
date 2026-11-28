package io.github.tuxkoh.bcsfe.core;

import org.junit.Test;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import static org.junit.Assert.*;

public class ConsumableLayoutTest {
    private static int read(byte[] raw,int p){return java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(p);}
    private static void put(byte[] raw,int p,int value){java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(p,value);}
    private static void hash(byte[] raw,SaveDocument.Region region)throws Exception{
        MessageDigest md=MessageDigest.getInstance("MD5");md.update(region.packageSuffix().getBytes(StandardCharsets.US_ASCII));
        md.update(raw,0,raw.length-32);System.arraycopy(HexFormat.of().formatHex(md.digest()).getBytes(StandardCharsets.US_ASCII),0,raw,raw.length-32,32);
    }
    private static int field(SaveDocument d,String method)throws Exception{
        Method m=SaveDocument.class.getDeclaredMethod(method);m.setAccessible(true);return (Integer)m.invoke(d);
    }
    @Test public void amount29InsideShiftedInventoryCannotBecomeItsHeader()throws Exception{
        for(SaveDocument.Region region:SaveDocument.Region.values()){
            SaveDocument baseline=SaveDocument.fromNewSaveTemplate(Files.readAllBytes(Path.of("src/main/assets/new_saves/"+region.code()+".save")));
            int[] amounts=new int[29];for(int i=0;i<29;i++){amounts[i]=i+20;baseline.setCatfruit(i,amounts[i]);}
            baseline.setCatfruit(5,29);amounts[5]=29;
            byte[] raw=baseline.toBytes();int header=field(baseline,"newDialogs2Offset"),count=read(raw,header);
            assertTrue(count>=6);
            // Six fewer dialogue ints put a false 29 nearer the old estimate.
            byte[] shifted=new byte[raw.length-24];
            System.arraycopy(raw,0,shifted,0,header+4);put(shifted,header,count-6);
            System.arraycopy(raw,header+28,shifted,header+4,raw.length-header-28);hash(shifted,region);
            int inventory=-1;
            for(int p=0;p<shifted.length-120;p++){
                if(read(shifted,p)!=29)continue;
                boolean match=true;for(int i=0;i<29;i++)if(read(shifted,p+4+i*4)!=amounts[i]){match=false;break;}
                if(match){assertEquals(-1,inventory);inventory=p;}
            }
            assertTrue(inventory>=0);
            for(int i=0;i<29;i++){
                SaveDocument d=SaveDocument.open(shifted);assertArrayEquals(amounts,d.catfruit());
                assertArrayEquals(baseline.catseyes(),d.catseyes());assertArrayEquals(baseline.catamins(),d.catamins());
                d.setCatfruit(i,0);byte[] expected=shifted.clone();put(expected,inventory+4+i*4,0);hash(expected,region);
                assertArrayEquals("Only the chosen item and checksum may change",expected,d.toBytes());
            }
            SaveDocument all=SaveDocument.open(shifted);all.setAllCatfruit(998);
            byte[] expected=shifted.clone();for(int i=0;i<29;i++)put(expected,inventory+4+i*4,998);hash(expected,region);
            assertArrayEquals(expected,all.toBytes());
            // Existing unknown inventory values do not change the field boundaries.
            put(shifted,inventory+4,2000);hash(shifted,region);
            SaveDocument overLimit=SaveDocument.open(shifted);assertEquals(2000,overLimit.catfruit()[0]);
            overLimit.setCatfruit(23,0);expected=shifted.clone();put(expected,inventory+4+23*4,0);hash(expected,region);
            assertArrayEquals(expected,overLimit.toBytes());
            // A broken count must not fall back to overlapping independent lists.
            put(shifted,inventory+120,0);hash(shifted,region);SaveDocument broken=SaveDocument.open(shifted);
            assertThrows(RuntimeException.class,()->broken.setCatfruit(23,0));assertArrayEquals(shifted,broken.toBytes());
        }
    }
}

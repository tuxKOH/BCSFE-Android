package io.github.tuxkoh.bcsfe;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CatPackStoreTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void matchingLanguageNeedsNoTranslation() {
        assertNull(CatPackStore.translation("jp", Locale.JAPAN));
        assertNull(CatPackStore.translation("tw", Locale.TAIWAN));
        assertNull(CatPackStore.translation("tw", Locale.forLanguageTag("zh-Hant")));
        assertNull(CatPackStore.translation("en", Locale.UK));
        assertNull(CatPackStore.translation("kr", Locale.KOREA));
        assertEquals("names-zh.tsv", CatPackStore.translation("tw", Locale.CHINA).name);
        assertEquals("names-hant.tsv", CatPackStore.translation("jp", Locale.TAIWAN).name);
        assertEquals("names-en.tsv", CatPackStore.translation("jp", Locale.US).name);
    }

    @Test public void brokenMirrorDoesNotReplaceLocalFile() throws Exception {
        File dir = temp.getRoot();
        CatPackStore pack = CatPackStore.translation("jp", Locale.US);
        byte[] original = {1, 2, 3};
        Files.write(pack.file(dir).toPath(), original);
        for (int size : new int[]{12, pack.size, pack.size + 1}) {
            assertThrows(IOException.class, () -> pack.install(dir,
                    new ByteArrayInputStream(new byte[size]), 0, (host, percent) -> {}));
            assertArrayEquals(original, Files.readAllBytes(pack.file(dir).toPath()));
            assertArrayEquals(new String[]{pack.name}, dir.list());
        }
    }
}

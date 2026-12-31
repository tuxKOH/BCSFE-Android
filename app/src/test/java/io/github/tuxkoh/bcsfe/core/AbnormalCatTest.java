package io.github.tuxkoh.bcsfe.core;

import static org.junit.Assert.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class AbnormalCatTest {
    private SaveDocument template(String region) throws Exception {
        return SaveDocument.fromNewSaveTemplate(Files.readAllBytes(
                Path.of("src/main/assets/new_saves/"+region+".save")));
    }

    @Test public void japaneseGuideCoversNamedAndNumberedHiddenCats() throws Exception {
        SaveDocument doc = template("jp");
        String[] names = new String[doc.catCount()];
        names[53] = "エヴァンジェリスト / フィリバスター";
        names[155] = "156-1 / 156-2 / 156-3";
        names[215] = "マルコ / マルコCC";
        names[887] = "888_1";
        boolean[] hidden = doc.abnormalCats(names);
        assertTrue(hidden[53]);
        assertTrue(hidden[155]);
        assertTrue(hidden[887]);
        assertFalse(hidden[215]);
        assertFalse(hidden[156]);
        doc.unlockAllCats();
        doc.setCatBaseLevel(53, 20);
        doc.removeCats(hidden);
        SaveDocument reopened = SaveDocument.open(doc.toBytes());
        assertEquals(20,reopened.catBaseLevel(53));
        for(int i=0;i<doc.catCount();i++)
            assertEquals("cat "+i,GameDataRules.catObtainable(doc.region(),doc.gameVersion(),i),reopened.catUnlocked(i));
    }

    @Test public void internationalFiltersDoNotHideNamedOrHyphenatedCats() throws Exception {
        for (String region : new String[]{"tw","kr","en"}) {
            SaveDocument doc = template(region);
            String[] names = new String[156];
            names[0] = "\" /  / \"";
            names[53] = "Named cat";
            names[155] = "156-1";
            boolean[] hidden = doc.abnormalCats(names);
            assertTrue(hidden[0]);
            assertFalse(hidden[53]);
            assertFalse(hidden[155]);
            assertFalse(hidden[156]);
        }
    }

    @Test public void individualTalentChangesSurviveReopenAndStayOnSelectedCat() throws Exception {
        SaveDocument doc = template("jp");
        int cat = 9;
        SaveDocument.TalentValue first = doc.catTalents(cat).get(0);
        doc.setCatTalentLevelById(cat,first.id,1);
        doc = SaveDocument.open(doc.toBytes());
        assertEquals(1,doc.catTalents(cat).get(0).level);
        assertTrue(doc.catUnlocked(cat));
        assertFalse(doc.catUnlocked(53));
        doc.maxCatTalents(cat);
        for (SaveDocument.TalentValue t : SaveDocument.open(doc.toBytes()).catTalents(cat))
            assertEquals(t.maxLevel,t.level);
    }

    @Test public void numberedPlaceholdersAreRemovedInEveryRegion() throws Exception {
        int[] ids = {729,732,734,739,755,761,764,770,775,782,800,802,
                812,816,818,821,825,838,839,855,860,875,876,887};
        for (SaveDocument.Region region : SaveDocument.Region.values()) {
            SaveDocument doc = template(region.code());
            String[] names = new String[doc.catCount()];
            for (int id : ids) names[id] = (id + 1) + "_1";
            names[0] = "Cat_1";
            names[1] = "Tank Cat / 2_2";
            names[2] = "4_1";
            names[3] = "\"4_1 / 4_2 / 4_3\"";
            boolean[] hidden = doc.abnormalCats(names);
            assertTrue(hidden[3]);
            doc.unlockAllCats();
            doc.removeCats(hidden);
            SaveDocument reopened = SaveDocument.open(doc.toBytes());
            for (int id : ids) {
                assertTrue(region + " ID " + id, hidden[id]);
                assertFalse(reopened.catUnlocked(id));
            }
            for (int id = 0; id < 3; id++) assertTrue(reopened.catUnlocked(id));
        }
    }
}

package io.github.tuxkoh.bcsfe.core;

import static io.github.tuxkoh.bcsfe.core.BatchPlan.Field.*;
import io.github.tuxkoh.bcsfe.core.SaveDocument.StageMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Menu row numbers are one-based. Native IDs and stage indices keep their game values. */
final class BatchActions {
    private final Map<String,BatchPlan.Action> entries=new LinkedHashMap<>();
    static Map<String,BatchPlan.Action> catalog() {
        return Collections.unmodifiableMap(new BatchActions().entries);
    }
    private void add(String path,BatchPlan.Edit edit,BatchPlan.Field... fields) {
        if (entries.put(path,new BatchPlan.Action(path,edit,fields))!=null) throw new AssertionError(path);
    }
    private static void require(boolean condition) { if (!condition) throw new IllegalArgumentException(); }

    private BatchActions() {
        add("1-2",(d,a)->d.convertRegion(SaveDocument.Region.values()[a[0]-1]),REGION);
        add("1-3",(d,a)->d.convertGameVersion(GameVersions.conversionById(d.region(),a[0])),VERSION);
        add("2-1",(d,a)->d.setCatFood(a[0]),VALUE);
        add("2-2",(d,a)->d.setXp(a[0]),VALUE);
        add("2-3-1",(d,a)->d.setNormalTickets(a[0]),AMOUNT);
        add("2-3-2",(d,a)->d.setRareTickets(a[0]),AMOUNT);
        add("2-3-3",(d,a)->d.setPlatinumTickets(a[0]),AMOUNT);
        add("2-3-4",(d,a)->d.setLegendTickets(a[0]),AMOUNT);
        add("2-3-5",(d,a)->d.tradeRareTickets(a[0]),AMOUNT);
        add("2-4-1",(d,a)->d.setPlatinumShards(a[0]),AMOUNT);
        add("2-4-2",(d,a)->d.setNp(a[0]),AMOUNT);
        add("2-4-3",(d,a)->d.setLeadership(a[0]),AMOUNT);
        add("2-5-1",(d,a)->d.setBattleItem(a[0]-1,a[1]),ROW,AMOUNT);
        add("2-5-2-1",(d,a)->d.setEndlessBattleDurationMinutes(a[0],a[1]),ID,MINUTES);
        add("2-5-2-2",(d,a)->{for(int i=0;i<6;i++) d.setEndlessBattleDurationMinutes(i,a[0]);},MINUTES);
        add("2-6-1",(d,a)->d.setCatseye(a[0]-1,a[1]),ROW,AMOUNT);
        add("2-6-2-1",(d,a)->d.setCatfruit(a[0]-1,a[1]),ROW,AMOUNT);
        add("2-6-2-2",(d,a)->d.setAllCatfruit(a[0]),AMOUNT);
        add("2-6-3",(d,a)->d.setCatamin(a[0]-1,a[1]),ROW,AMOUNT);
        add("2-7-1-1",(d,a)->{
            require(d.talentOrbGrade(a[0])>=0);
            d.addTalentOrb(a[0],a[1]);
        },ID,AMOUNT);
        add("2-7-1-2",(d,a)->d.setTalentOrbAmount(a[0]-1,a[1]),ROW,AMOUNT);
        add("2-7-1-3",(d,a)->d.removeTalentOrb(a[0]-1),ROW);
        add("2-7-1-4",(d,a)->d.setTalentOrbsAtGrade(a[0]==6 ? -1 : a[0]-1,a[1]),ROW,AMOUNT);
        add("2-7-2",BatchActions::material,ROW,AMOUNT);
        add("2-8-1",(d,a)->d.setEventTicket(a[0],a[1]),ID,AMOUNT);
        add("2-8-2",(d,a)->d.setLuckyTicket(a[0],a[1]),ID,AMOUNT);
        add("2-8-3-1",(d,a)->d.setTreasureChest(a[0]-1,a[1]),ROW,AMOUNT);
        add("2-8-3-2",(d,a)->d.setHundredMillionTicket(a[0]),AMOUNT);
        add("2-8-4-1",(d,a)->d.addSchemeItem(a[0]),ID);
        add("2-8-4-2",(d,a)->d.removeSchemeItem(a[0]),ID);
        add("3-1-2",(d,a)->d.unlockAllObtainableCats());
        add("3-1-3",(d,a)->d.unlockAllCats());
        add("3-1-4",(d,a)->d.removeAllCats());
        add("3-1-5",(d,a)->{require(a[0]>=1 && a[0]<=60);d.setAllCatBaseLevels(a[0]);},LEVEL);
        add("3-1-6",(d,a)->{require(a[0]<=70);d.setAllCatPlusLevels(a[0]);},PLUS);
        // Resolved by the regional names provider in BatchPlan.
        add("3-1-7",(d,a)->{throw new IllegalStateException("Missing regional catalog");});
        add("3-1-8",(d,a)->d.resetAllCats());
        add("3-2-1",(d,a)->d.unlockTrueForms());
        add("3-2-2",(d,a)->d.forceTrueForms());
        add("3-2-3",(d,a)->d.removeTrueForms());
        add("3-2-4",(d,a)->d.unlockFourthForms());
        add("3-2-5",(d,a)->d.forceFourthForms());
        add("3-2-6",(d,a)->d.removeFourthForms());
        add("3-3-1",(d,a)->d.setCatGuideCollected(a[0],!d.catGuideCollected(a[0])),CAT);
        add("3-3-2",(d,a)->{
            SaveDocument.TalentValue talent=d.catTalents(a[0]).get(a[1]-1);
            d.setCatTalentLevelById(a[0],talent.id,a[2]);
        },CAT,ROW,LEVEL);
        add("3-3-3",(d,a)->d.setAllCatGuideCollected(true));
        add("3-3-4",(d,a)->d.setAllCatGuideCollected(false));
        add("3-3-5",(d,a)->d.maxAllCatTalents());
        add("3-4-1",(d,a)->d.addStorageCats(a[0],a[1]),CAT,AMOUNT);
        add("3-4-2",(d,a)->d.addStorageSpecialSkills(a[0],a[1]),ID,AMOUNT);
        add("3-4-3",(d,a)->d.removeOccupiedStorageItem(a[0]-1),ROW);
        add("3-4-4",(d,a)->d.clearStorage());
        add("3-4-5",(d,a)->{
            int i=a[0]-1;
            require(i<d.specialSkillCount() && a[1]>=1 && a[1]<=2);
            if(a[1]==1) d.setSpecialSkillBaseLevel(i,a[2]);
            else d.setSpecialSkillPlusLevel(i,a[2]);
        },ROW,ROW,VALUE);
        stages();
        add("5-1-1",(d,a)->d.setGamatotoLevel(a[0]),LEVEL);
        add("5-1-2",(d,a)->d.setGamatotoXp(a[0]),VALUE);
        add("5-1-3",SaveDocument::setGamatotoHelperRarityAmounts,HELPER1,HELPER2,HELPER3,HELPER4,HELPER5);
        add("5-2-1",BatchActions::material,ROW,AMOUNT);
        add("5-2-2",(d,a)->d.setOtotoEngineers(a[0]),AMOUNT);
        add("5-2-3",(d,a)->{
            int i=a[0]-1, part=a[1]-1-(d.cannonId(i)==0 ? 0 : 1);
            if (part<0) d.setCannonDevelopment(i,a[2]);
            else d.setCannonPartLevel(i,part,a[2]-(part==0?1:0));
        },ROW,PART,VALUE);
        add("5-2-4",(d,a)->d.maxAllCannons());
        add("5-3-1",(d,a)->d.setCatShrineLevel(a[0]),LEVEL);
        add("5-3-2",(d,a)->d.setCatShrineXp(a[0]),VALUE);
        add("5-3-3",(d,a)->d.setCatShrineGone(false));
        add("5-3-4",(d,a)->d.setCatShrineGone(true));
        add("7-1-1",(d,a)->d.setRareSeed(Integer.toUnsignedLong(a[0])),SEED);
        add("7-1-2",(d,a)->d.setNormalSeed(Integer.toUnsignedLong(a[0])),SEED);
        add("7-1-3",(d,a)->d.setEventSeed(Integer.toUnsignedLong(a[0])),SEED);
        add("8-1-1",(d,a)->d.fixGamatotoCrash());
        add("8-1-2",(d,a)->d.fixOtotoValues());
        add("8-1-3",(d,a)->d.fixTimeErrors(System.currentTimeMillis()/1000L));
        add("8-2-1",(d,a)->d.unlockEquipMenu());
        add("8-2-2",(d,a)->d.fixOfficerPass());
        add("9-1-1",(d,a)->d.setUnlockedLineups(a[0]),AMOUNT);
        add("9-1-2",(d,a)->{
            d.resetGambling(SaveDocument.GamblingTable.WILDCAT_SLOTS);
            d.resetGambling(SaveDocument.GamblingTable.CAT_SCRATCHER);
        });
        add("9-2-1",(d,a)->d.setPlayTimeComponents(a[0],a[1],a[2]),HOURS,MIN,SEC);
        add("9-2-2",(d,a)->{
            int i=a[0]-2;
            require(i>=0 && i<d.enemyGuideCount());
            d.setEnemyGuideUnlocked(i,!d.enemyGuideUnlocked(i));
        },ID);
        add("9-2-3",(d,a)->d.setAllEnemyGuide(true));
        add("9-2-4",(d,a)->d.setAllEnemyGuide(false));
        add("9-3-1-1",(d,a)->d.setEligibleUserRankRewardClaimed(a[0],true),ID);
        add("9-3-1-2",(d,a)->d.setEligibleUserRankRewardClaimed(a[0],false),ID);
        add("9-3-1-3",(d,a)->d.fixUserRankRewards());
        add("9-3-1-4",(d,a)->d.closeUserRankNotifications());
        add("9-3-1-5",(d,a)->d.markAllEligibleUserRankRewardsClaimed());
        add("9-3-2",(d,a)->d.setLabyrinthMedal(a[0]-1,a[1]),ROW,AMOUNT);
        for(int option=1;option<=3;option++) {
            int state=option==1 ? 2 : option==2 ? 4 : 0;
            add("9-3-3-"+option,(d,a)->{
                require(Arrays.stream(d.missionIds()).anyMatch(id->id==a[0]));
                d.setMissionCompletion(a[0],state);
            },ID);
        }
        add("9-3-4-1",(d,a)->d.addMedal(a[0]),ID);
        add("9-3-4-2",(d,a)->{
            int[] owned=d.medalIds();
            for(int i=0;i<owned.length;i++) if(owned[i]==a[0]) { d.removeMedal(i); return; }
            throw new IllegalArgumentException();
        },ID);
        add("9-4-1",(d,a)->d.grantGoldPass(a[0],System.currentTimeMillis()/1000L,30),ID);
        add("9-4-2",(d,a)->d.removeGoldPass());
        add("9-4-3",(d,a)->d.setRestartPackState(1));
    }

    private static void material(SaveDocument d,int[] a) {
        int count=d.baseMaterialCount();
        if (a[0]==count+1) for(int i=0;i<count;i++) d.setBaseMaterial(i,a[1]);
        else d.setBaseMaterial(a[0]-1,a[1]);
    }

    private void stages() {
        add("4-1-1",(d,a)->d.clearTutorial());
        add("4-1-2",(d,a)->{for(int i=0;i<d.storyChapterCount();i++) d.clearStoryChapter(i,true);});
        add("4-1-3",(d,a)->d.setStoryClearTimes(a[0]-1,a[1],a[2]),CHAPTER,STAGE,CLEARS);
        add("4-1-4",(d,a)->d.clearStoryChapter(a[0]-1,true),CHAPTER);
        add("4-1-5",(d,a)->d.clearStoryChapter(a[0]-1,false),CHAPTER);
        add("4-1-6",(d,a)->d.enableFilibusterStage(new java.util.Random().nextInt(48)));
        add("4-2-1",(d,a)->d.setStoryTreasure(a[0]-1,a[1],a[2]),CHAPTER,STAGE,GRADE);
        add("4-2-2",(d,a)->d.setStoryChapterTreasures(a[0]-1,a[1]),CHAPTER,GRADE);
        add("4-2-3",(d,a)->{for(int i=0;i<d.storyChapterCount();i++) d.setStoryChapterTreasures(i,3);});
        add("4-2-4-1",(d,a)->d.setOutbreakCleared(a[0]-1,a[1]-1,!d.outbreakCleared(a[0]-1,a[1]-1)),CHAPTER,ROW);
        add("4-2-4-2",(d,a)->d.setOutbreakChapterCleared(a[0]-1,true),CHAPTER);
        add("4-2-4-3",(d,a)->d.setOutbreakChapterCleared(a[0]-1,false),CHAPTER);
        add("4-2-5",(d,a)->d.unlockAkuRealm());
        add("4-2-6",(d,a)->d.setAkuProgress(a[0],a[1]),PROGRESS,CLEARS);
        add("4-3-1",(d,a)->d.setChallengeScore(a[0]),SCORE);
        add("4-3-2",(d,a)->d.setDojoScore(a[0]),SCORE);
        add("4-3-3",(d,a)->d.setTimedScore(a[0],a[1],a[2]),ID,STAGE,SCORE);
        add("4-4-1",(d,a)->d.addActiveEnigmaStage(a[0],System.currentTimeMillis()/1000L),ID);
        add("4-4-2",(d,a)->d.clearActiveEnigmaStages());
        maps("4-3-4",StageMap.DOJO,0,0,-1);
        maps("4-4-3",StageMap.GAUNTLETS,0,0,-1);
        maps("4-4-4",StageMap.COLLAB_GAUNTLETS,0,0,-1);
        maps("4-4-5",StageMap.ENIGMA_CLEARS,0,0,-1);
        maps("4-5-1",StageMap.EVENT,0,1,48);
        maps("4-5-2",StageMap.EVENT,500,0,435);
        maps("4-5-3",StageMap.EVENT,1000,0,272);
        maps("4-6-1",StageMap.UNCANNY,0,0,-1);
        maps("4-6-2",StageMap.CATAMIN,0,0,-1);
        maps("4-6-3",StageMap.BEHEMOTH,0,0,-1);
        maps("4-7-1",StageMap.LEGEND_QUEST,0,0,-1);
        maps("4-7-2",StageMap.TOWER,0,0,-1);
        maps("4-7-3",StageMap.ZERO_LEGENDS,0,0,-1);
    }

    private void maps(String path,StageMap type,int base,int min,int max) {
        add(path+"-1-1",(d,a)->{
            require(a[0]>=min && a[0]<=(max<0 ? d.stageMapCount(type)-1 : max));
            d.setStageMapClearTimes(type,base+a[0],a[1],a[2],a[3]);
        },MAP,STAR,STAGE,CLEARS);
        add(path+"-1-2",(d,a)->{
            require(a[0]>=min && a[0]<=(max<0 ? d.stageMapCount(type)-1 : max));
            d.clearStageMap(type,base+a[0],true,a[1]);
        },MAP,CROWNS);
        add(path+"-1-3",(d,a)->{
            require(a[0]>=min && a[0]<=(max<0 ? d.stageMapCount(type)-1 : max));
            reset(d,type,base+a[0],base+a[0]);
        },MAP);
        add(path+"-2-1",(d,a)->{
            require(a[0]>=min && a[1]>=a[0] && a[1]<=(max<0 ? d.stageMapCount(type)-1 : max));
            clear(d,type,base+a[0],base+a[1],a[2]);
        },FIRST,LAST,CROWNS);
        add(path+"-2-2",(d,a)->{
            require(a[0]>=min && a[1]>=a[0] && a[1]<=(max<0 ? d.stageMapCount(type)-1 : max));
            reset(d,type,base+a[0],base+a[1]);
        },FIRST,LAST);
        add(path+"-3",(d,a)->clear(d,type,base+min,base+(max<0 ? d.stageMapCount(type)-1 : max),a[0]),CROWNS);
    }

    private static void reset(SaveDocument d,StageMap type,int first,int last) {
        if(type==StageMap.UNCANNY || (type==StageMap.EVENT && first>=1 && last<=48)) {
            int crowns=d.stageMapMaxStarCount(type,first);
            for(int i=first+1;i<=last;i++) crowns=Math.min(crowns,d.stageMapMaxStarCount(type,i));
            d.clearStageMaps(type,first,last,false,crowns);
        } else d.clearStageMaps(type,first,last,false);
    }

    private static void clear(SaveDocument d, StageMap type,int first,int last,int crowns) {
        if(type==StageMap.ZERO_LEGENDS) d.clearStageMapsUpToConfiguredCrowns(type,first,last,true,crowns);
        else d.clearStageMaps(type,first,last,true,crowns);
    }
}

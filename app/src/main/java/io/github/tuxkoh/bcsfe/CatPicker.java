package io.github.tuxkoh.bcsfe;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import io.github.tuxkoh.bcsfe.core.SaveDocument;
import java.util.ArrayList;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

/** Selection is keyed by native cat ID, independent of search order and active filters. */
final class CatPicker {
    private CatPicker() {}

    private static int dp(AppCompatActivity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static String[] names(AppCompatActivity activity, SaveDocument document) {
        return activity.getResources().getStringArray(switch(document.region()) {
            case EN -> R.array.cat_names_en;
            case JP -> R.array.cat_names_jp;
            case KR -> R.array.cat_names_kr;
            case TW -> R.array.cat_names_tw;
        });
    }

    static boolean[] abnormalSelection(AppCompatActivity activity, SaveDocument document) {
        return document.abnormalCats(names(activity,document));
    }

    static String title(AppCompatActivity activity, SaveDocument document, int id) {
        String[] names = names(activity, document);
        String name = id<names.length ? names[id].split(" / ",-1)[0] : "";
        return activity.getString(R.string.cat_named_title,
                name.isEmpty() ? activity.getString(R.string.cat_abnormal) : name,id);
    }

    static void show(AppCompatActivity activity, EditorPages pages, SaveDocument document,
                     UnaryOperator<String> normalizeSearch, BiConsumer<Integer,String> individual,
                     BiConsumer<int[],String[]> batchEdit) {
        String[] names = names(activity,document);
        CatPacks packs=new CatPacks(activity,document.region().code());
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 16),dp(activity, 8),dp(activity, 16),0);
        int[] stage = {0};
        boolean[] hideAbnormal = {false};
        boolean[] ownedOnly = {false};
        boolean[] rarities = {true,true,true,true,true,true};
        boolean[] batchMode = {false};
        java.util.LinkedHashSet<Integer> selection = new java.util.LinkedHashSet<>();
        MaterialButton batch = new MaterialButton(activity);
        batch.setText(R.string.cat_batch_select);
        EditText search = new EditText(activity);
        search.setSingleLine(true);
        search.setHint(R.string.cat_search_hint);

        TextView dragHint = new TextView(activity);
        dragHint.setText(R.string.cat_batch_drag_hint);
        dragHint.setTextColor(activity.getColor(R.color.muted));
        dragHint.setTextSize(12);
        dragHint.setPadding(0,0,0,dp(activity, 8));
        LinearLayout tools=new LinearLayout(activity);
        tools.setGravity(android.view.Gravity.CENTER_VERTICAL);
        tools.addView(dragHint,new LinearLayout.LayoutParams(0,-2,1));
        MaterialButton addons=new MaterialButton(activity,null,com.google.android.material.R.attr.borderlessButtonStyle);
        addons.setText(R.string.pack_title);
        addons.setTextSize(13);
        addons.setPadding(dp(activity,8),0,dp(activity,8),0);
        addons.setOnClickListener(v->pages.select("3-1-1-P",()->packs.show(pages)));
        tools.addView(addons);
        body.addView(tools);
        ListView list = new ListView(activity);
        body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        TextView empty = new TextView(activity);
        empty.setText(R.string.cat_search_empty);
        body.addView(empty);
        list.setEmptyView(empty);
        ArrayList<Integer> ids = new ArrayList<>();
        ArrayList<CharSequence> rows = new ArrayList<>();
        boolean classic=EditorPages.classic(activity);
        if (!classic) {
            list.setDivider(null);
            list.setDividerHeight(dp(activity, 6));
        }
        ArrayAdapter<CharSequence> adapter = new ArrayAdapter<>(activity,0,rows) {
            @Override public View getView(int position, View row, ViewGroup parent) {
                if (classic) {
                    TextView item = row instanceof TextView ? (TextView) row :
                            (TextView)activity.getLayoutInflater().inflate(android.R.layout.simple_list_item_1,parent,false);
                    item.setText(activity.getString(R.string.cat_named_row,getItem(position),ids.get(position)));
                    packs.bind(item,ids.get(position),stage[0]);
                    return item;
                }
                if (row == null) row = activity.getLayoutInflater().inflate(R.layout.row_editor_item,parent,false);
                int id = ids.get(position);
                ((TextView) row.findViewById(R.id.rowIndex)).setText(String.valueOf(id));
                TextView title=row.findViewById(R.id.rowTitle);
                title.setText(getItem(position));
                packs.bind(title,id,stage[0]);
                TextView status = row.findViewById(R.id.rowMeta);
                boolean owned = document.catUnlocked(id);
                status.setTextColor(activity.getColor(owned ? R.color.primary : R.color.muted));
                status.setText(owned ? activity.getString(R.string.cat_owned_level,
                        document.catBaseLevel(id),document.catPlusLevel(id)) : activity.getString(R.string.cat_not_owned));
                return row;
            }
        };
        ArrayAdapter<CharSequence> batchAdapter = new ArrayAdapter<>(activity,android.R.layout.simple_list_item_multiple_choice,rows) {
            @Override public View getView(int position, View row, ViewGroup parent) {
                TextView item = (TextView) super.getView(position,row,parent);
                item.setText(android.text.TextUtils.concat(String.valueOf(ids.get(position)), "  ", getItem(position)));
                packs.bind(item,ids.get(position),stage[0]);
                return item;
            }
        };
        list.setAdapter(adapter);
        int count = document.catCount();
        String[] searchable = new String[count];
        String[][] forms = new String[count][];
        boolean[] abnormalIds = document.abnormalCats(names);
        String[][] original = new String[count][];
        for (int id=0; id<count; id++) {
            String raw = id<names.length ? names[id] : "";
            original[id] = raw.split(" / ",-1);
            forms[id] = original[id].clone();
        }
        DragSelectionController[] drag = {null};
        Runnable filter = () -> {
            if (drag[0] != null) drag[0].cancel();
            String query = normalizeSearch.apply(search.getText().toString());
            boolean numericQuery = query.matches("[0-9]+");
            String normalizedId = numericQuery ? query.replaceFirst("^0+(?!$)","") : "";
            adapter.setNotifyOnChange(false);
            ids.clear(); adapter.clear();
            boolean allRarities = true;
            for(boolean enabled:rarities) allRarities &= enabled;
            for(int id=0;id<count;id++) {
                boolean abnormal = abnormalIds[id];
                if(hideAbnormal[0] && abnormal) continue;
                if(ownedOnly[0] && !document.catUnlocked(id)) continue;
                if(!abnormal && (stage[0]>=forms[id].length || forms[id][stage[0]].isEmpty())) continue;
                int rarity = allRarities ? 0 : document.catRarity(id);
                if(!allRarities && (rarity<0 || rarity>=rarities.length || !rarities[rarity])) continue;
                String name = stage[0]<forms[id].length ? forms[id][stage[0]] : forms[id][0];
                if (abnormal) name = name.isEmpty() ? activity.getString(R.string.cat_abnormal)
                        : activity.getString(R.string.cat_abnormal_named,name);
                if(!query.isEmpty() && !(numericQuery ? Integer.toString(id).equals(normalizedId) : searchable[id].contains(query))) continue;
                ids.add(id);
                CharSequence display = name;
                if(abnormal) {
                    android.text.SpannableString red = new android.text.SpannableString(display);
                    red.setSpan(new android.text.style.ForegroundColorSpan(android.graphics.Color.rgb(186,26,26)),0,red.length(),0);
                    display = red;
                }
                adapter.add(display);
            }
            adapter.notifyDataSetChanged();
            batchAdapter.notifyDataSetChanged();
            list.clearChoices();
            if (batchMode[0]) for (int i=0;i<ids.size();i++) list.setItemChecked(i,selection.contains(ids.get(i)));
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {filter.run();list.setSelection(0);}
            public void afterTextChanged(Editable s) {}
        });
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(0,0,0,dp(activity, 8));
        body.addView(header, 0);
        MaterialButton cancel = new MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        cancel.setText(R.string.cat_batch_cancel);
        cancel.setVisibility(View.GONE);
        body.addView(cancel);
        header.addView(search,new LinearLayout.LayoutParams(0,dp(activity, 52),1));
        batch.setPadding(dp(activity, 12),0,dp(activity, 12),0);
        LinearLayout.LayoutParams batchParams = new LinearLayout.LayoutParams(-2,dp(activity, 52));
        batchParams.setMarginStart(dp(activity, 8));
        batchParams.setMarginEnd(dp(activity, 6));
        header.addView(batch,batchParams);
        MaterialButton filters = new MaterialButton(activity);
        filters.setIconResource(android.R.drawable.ic_menu_sort_by_size);
        filters.setIconTint(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.primary)));
        filters.setBackgroundTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.surface_tint)));
        filters.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        filters.setIconPadding(0);
        filters.setIconSize(dp(activity, 24));
        filters.setPadding(dp(activity, 12),0,dp(activity, 12),0);
        filters.setInsetTop(0);
        filters.setInsetBottom(0);
        filters.setCornerRadius(dp(activity, 16));
        filters.setContentDescription(activity.getString(R.string.cat_filters));
        androidx.core.view.ViewCompat.setTooltipText(filters,activity.getString(R.string.cat_filters));
        header.addView(filters,new LinearLayout.LayoutParams(dp(activity, 48),dp(activity, 48)));
        filters.setOnClickListener(v->{
            LinearLayout options = new LinearLayout(activity);
            options.setOrientation(LinearLayout.VERTICAL);
            options.setPadding(dp(activity, 24),dp(activity, 8),dp(activity, 24),0);
            com.google.android.material.button.MaterialButtonToggleGroup stages = new com.google.android.material.button.MaterialButtonToggleGroup(activity);
            stages.setSingleSelection(true);
            stages.setSelectionRequired(true);
            int[] stageIds = new int[4];
            for(int i=0;i<4;i++) {
                MaterialButton segment = new MaterialButton(activity);
                stageIds[i]=View.generateViewId();
                segment.setId(stageIds[i]);
                segment.setText(activity.getString(R.string.cat_filter_stage_short,i+1));
                segment.setContentDescription(activity.getString(R.string.cat_filter_stage,i+1));
                segment.setTextSize(14);
                segment.setSingleLine(true);
                segment.setMinWidth(0);
                segment.setMinimumWidth(0);
                segment.setPadding(0,0,0,0);
                segment.setInsetTop(0);
                segment.setInsetBottom(0);
                segment.setCornerRadius(dp(activity, 16));
                segment.setStrokeWidth(dp(activity, 1));
                segment.setStrokeColor(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.divider)));
                segment.setBackgroundTintList(androidx.appcompat.content.res.AppCompatResources.getColorStateList(activity,R.color.cat_segment_background));
                segment.setTextColor(androidx.appcompat.content.res.AppCompatResources.getColorStateList(activity,R.color.cat_segment_text));
                stages.addView(segment,new LinearLayout.LayoutParams(0,dp(activity, 48),1));
            }
            options.addView(stages,new LinearLayout.LayoutParams(-1,dp(activity, 48)));
            stages.check(stageIds[stage[0]]);
            stages.addOnButtonCheckedListener((group,checkedId,checked)->{
                if(!checked)return;
                for(int i=0;i<stageIds.length;i++)if(stageIds[i]==checkedId){stage[0]=i;filter.run();break;}
            });
            com.google.android.material.materialswitch.MaterialSwitch abnormal = new com.google.android.material.materialswitch.MaterialSwitch(activity);
            abnormal.setTrackTintList(androidx.appcompat.content.res.AppCompatResources.getColorStateList(activity,R.color.cat_segment_background));
            abnormal.setThumbTintList(androidx.appcompat.content.res.AppCompatResources.getColorStateList(activity,R.color.cat_segment_text));
            abnormal.setTrackDecorationTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.divider)));
            abnormal.setTextColor(activity.getColor(R.color.ink));
            abnormal.setText(AppDialog.option(activity,5,activity.getString(R.string.cat_filter_abnormal)));
            abnormal.setChecked(hideAbnormal[0]);
            LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(-1,dp(activity, 64));
            switchParams.topMargin=dp(activity, 12);
            options.addView(abnormal,switchParams);
            abnormal.setOnCheckedChangeListener((button,checked) -> {
                hideAbnormal[0] = checked;
                if (checked && batchMode[0] && selection.removeIf(id -> abnormalIds[id])) {
                    batch.setText(activity.getString(R.string.cat_batch_done,selection.size()));
                    batch.setEnabled(!selection.isEmpty());
                }
                filter.run();
            });
            com.google.android.material.materialswitch.MaterialSwitch owned = new com.google.android.material.materialswitch.MaterialSwitch(activity);
            owned.setTrackTintList(androidx.appcompat.content.res.AppCompatResources.getColorStateList(activity,R.color.cat_segment_background));
            owned.setThumbTintList(androidx.appcompat.content.res.AppCompatResources.getColorStateList(activity,R.color.cat_segment_text));
            owned.setTrackDecorationTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.divider)));
            owned.setTextColor(activity.getColor(R.color.ink));
            owned.setText(AppDialog.option(activity,6,activity.getString(R.string.cat_filter_owned)));
            owned.setChecked(ownedOnly[0]);
            LinearLayout.LayoutParams ownedParams = new LinearLayout.LayoutParams(-1,dp(activity, 64));
            options.addView(owned,ownedParams);
            owned.setOnCheckedChangeListener((button,checked)->{ownedOnly[0]=checked;filter.run();});
            TextView rarityTitle = new TextView(activity);
            rarityTitle.setText(R.string.cat_filter_rarity);
            rarityTitle.setTextColor(activity.getColor(R.color.muted));
            rarityTitle.setPadding(0,dp(activity, 12),0,dp(activity, 8));
            options.addView(rarityTitle);
            String[] labels = activity.getResources().getStringArray(R.array.cat_filter_rarities);
            for(int i=0;i<rarities.length;i++) {
                final int index=i;
                com.google.android.material.checkbox.MaterialCheckBox rarity = new com.google.android.material.checkbox.MaterialCheckBox(activity);
                rarity.setUseMaterialThemeColors(true);
                rarity.setTextColor(activity.getColor(R.color.ink));
                rarity.setText(AppDialog.option(activity,7+i,labels[i]));
                rarity.setChecked(rarities[i]);
                options.addView(rarity,new LinearLayout.LayoutParams(-1,dp(activity, 48)));
                rarity.setOnCheckedChangeListener((button,checked)->{rarities[index]=checked;filter.run();});
            }
            android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
            scroll.addView(options);
            new AppDialog(activity).setTitle(R.string.cat_filters).setView(scroll).setPositiveButton(R.string.close,null).show();
        });
        EditorPages.Page picker = pages.push(activity.getString(R.string.cat_picker_title), body);
        picker.onReturn = () -> {
            if (!ownedOnly[0]) { adapter.notifyDataSetChanged(); return; }
            if (batchMode[0]) {
                selection.removeIf(id -> !document.catUnlocked(id));
                batch.setText(activity.getString(R.string.cat_batch_done,selection.size()));
                batch.setEnabled(!selection.isEmpty());
            }
            int first = list.getFirstVisiblePosition();
            int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
            filter.run();
            list.setSelectionFromTop(first, top);
        };
        Runnable beginBatch = () -> {
            if (batchMode[0]) return;
            int first = list.getFirstVisiblePosition();
            int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
            batchMode[0]=true;
            list.setAdapter(batchAdapter);
            list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
            batch.setText(activity.getString(R.string.cat_batch_done,selection.size()));
            batch.setEnabled(!selection.isEmpty());
            cancel.setVisibility(View.VISIBLE);
            filter.run();
            list.setSelectionFromTop(first,top);
        };
        drag[0] = new DragSelectionController(list,beginBatch,(first,last)->{
            for (int position=Math.max(0,first);position<=last && position<ids.size();position++) {
                selection.add(ids.get(position));
                list.setItemChecked(position,true);
            }
            batch.setText(activity.getString(R.string.cat_batch_done,selection.size()));
            batch.setEnabled(!selection.isEmpty());
        });

        batch.setOnClickListener(v -> {
            if (!batchMode[0]) { beginBatch.run(); return; }
            int[] chosen=selection.stream().mapToInt(Integer::intValue).toArray();
            String[] chosenNames=new String[chosen.length];
            for(int i=0;i<chosen.length;i++) {
                int id=chosen[i];
                String name=stage[0]<forms[id].length?forms[id][stage[0]]:"";
                chosenNames[i]=activity.getString(R.string.cat_named_title,name.isEmpty()?activity.getString(R.string.cat_abnormal):name,id);
            }
            pages.select(picker.path + "-B", () ->
                    batchEdit.accept(chosen, chosenNames));
        });
        list.setOnItemClickListener((parent,view,position,id)->{
            int selected=ids.get(position);
            if(batchMode[0]) {
                if(list.isItemChecked(position))selection.add(selected);else selection.remove(selected);
                batch.setText(activity.getString(R.string.cat_batch_done,selection.size()));
                batch.setEnabled(!selection.isEmpty());
                return;
            }
            String selectedName = stage[0]<forms[selected].length ? forms[selected][stage[0]] : "";
            String editorTitle = activity.getString(R.string.cat_named_title,selectedName.isEmpty()?activity.getString(R.string.cat_abnormal):selectedName,selected);
            pages.select(picker.path + "-" + selected, () -> individual.accept(selected, editorTitle));
        });
        packs.watch(()->{
            int first=list.getFirstVisiblePosition();
            int top=list.getChildCount()==0?0:list.getChildAt(0).getTop();
            for(int id=0;id<count;id++) {
                StringBuilder query=new StringBuilder(id<names.length?names[id]:"");
                for(int f=0;f<original[id].length;f++){
                    String raw=original[id][f];
                    String label=raw.isEmpty() || abnormalIds[id] ? raw : packs.display(id,f,raw);
                    forms[id][f]=label;
                    if(!label.equals(raw))query.append(" / ").append(label);
                }
                searchable[id]=normalizeSearch.apply(query.toString());
            }
            filter.run();
            if(first>=0)list.setSelectionFromTop(first,top);
        });
        picker.interceptBack = () -> {
            if (!batchMode[0]) return false;
            int first = list.getFirstVisiblePosition();
            int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
            batchMode[0]=false;selection.clear();list.clearChoices();
            list.setChoiceMode(ListView.CHOICE_MODE_NONE);list.setAdapter(adapter);
            batch.setText(R.string.cat_batch_select);batch.setEnabled(true);
            cancel.setVisibility(View.GONE);
            filter.run();
            list.setSelectionFromTop(first,top);
            return true;
        };
        cancel.setOnClickListener(v -> pages.back());
    }
}

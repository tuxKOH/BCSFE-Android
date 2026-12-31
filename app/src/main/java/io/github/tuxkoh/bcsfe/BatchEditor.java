package io.github.tuxkoh.bcsfe;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import io.github.tuxkoh.bcsfe.core.BatchPlan;
import io.github.tuxkoh.bcsfe.core.BatchPlan.Action;
import io.github.tuxkoh.bcsfe.core.BatchPlan.Field;
import io.github.tuxkoh.bcsfe.core.GameVersions;
import java.util.LinkedHashMap;
import java.util.Map;
import io.github.tuxkoh.bcsfe.core.SaveDocument;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** Manual picks produce exactly the same text as a clipboard import. */
final class BatchEditor {
    private final AppCompatActivity activity;
    private final EditorPages pages;
    private final SaveDocument source;
    private final Executor executor;
    private final EditorSearch labels;
    private final Map<String,Action> actions=new LinkedHashMap<>();
    private final Map<EditText,TextView> previews=new LinkedHashMap<>();
    private final UnaryOperator<String> normalize;
    private final Consumer<SaveDocument> commit;
    private final ArrayList<EditText> lines = new ArrayList<>();
    private final LinearLayout rows;
    private final TextView status;
    private final View run;
    private final EditorPages.Page page;

    BatchEditor(AppCompatActivity activity, EditorPages pages, SaveDocument source, Executor executor, EditorSearch labels,
                UnaryOperator<String> normalize, Consumer<SaveDocument> commit) {
        this.activity = activity;
        this.pages = pages;
        this.source = source;
        this.labels = labels;
        for (Action action : BatchPlan.actions()) actions.put(action.path,action);
        this.executor = executor;
        this.normalize = normalize;
        this.commit = commit;
        View body = activity.getLayoutInflater().inflate(R.layout.batch_executor,null);
        rows = body.findViewById(R.id.batchRows);
        status = body.findViewById(R.id.batchStatus);
        run = body.findViewById(R.id.batchRun);
        page = pages.push(activity.getString(R.string.batch_title), body);
        body.findViewById(R.id.batchAdd).setOnClickListener(v -> {
            if (lines.size() >= BatchPlan.MAX_LINES) { toast(R.string.batch_limit); return; }
            EditText input = add("");
            input.requestFocus();
            input.post(() -> activity.getSystemService(android.view.inputmethod.InputMethodManager.class)
                    .showSoftInput(input, 0));
        });
        body.findViewById(R.id.batchPick).setOnClickListener(v -> choose());
        body.findViewById(R.id.batchPaste).setOnClickListener(v -> paste());
        body.findViewById(R.id.batchCopy).setOnClickListener(v -> copy());
        run.setOnClickListener(v -> confirm());
        add("");
    }

    private void toast(int label) { Toast.makeText(activity,label,Toast.LENGTH_SHORT).show(); }

    private String[] array(int id) { return activity.getResources().getStringArray(id); }

    private String label(String path) {
        if (path.length()==1) return array(R.array.category_names)[Integer.parseInt(path)-1];
        if (path.equals("3-1-1")) return activity.getString(R.string.batch_group);
        String title=labels.label(path);
        if (title!=null) return title;
        int index=path.charAt(path.length()-1)-'1';
        if (path.startsWith("4-2-4-")) return array(R.array.outbreak_actions)[index];
        if (path.startsWith("4-") && path.length()>5) {
            if (path.length()==7) return array(R.array.map_scope_actions)[index];
            return array(path.charAt(6)=='1' ? R.array.stage_map_actions : R.array.stage_map_batch_actions)[index];
        }
        return path;
    }

    private String describe(BatchPlan.Command command, SaveDocument.Region region) {
        if (command.count()>0) {
            int field=command.path.charAt(command.path.length()-1)-'1';
            String name=activity.getString(R.string.batch_cats,command.count(),array(R.array.cat_batch_actions)[field]);
            if (field==4) return name;
            String value=switch(field) {
                case 0 -> activity.getString(command.arg(0)==1 ? R.string.yes : R.string.no);
                case 3 -> array(R.array.cat_form_stages)[command.arg(0)];
                default -> String.valueOf(command.arg(0));
            };
            return activity.getString(R.string.batch_value,name,value);
        }
        String name=label(command.path);
        if (command.arity()==0) return name;
        String value=command.values();
        if (command.path.equals("1-2")) value=array(R.array.transfer_regions)[command.arg(0)-1];
        if (command.path.equals("1-3"))
            value=MainActivity.formatVersion(GameVersions.conversionById(region,command.arg(0)));
        if (command.path.startsWith("4-") && command.path.length()>5)
            name=label(command.path.substring(0,5))+" · "+name;
        if (command.path.equals("3-4-5") && command.arg(0)<=array(R.array.special_skill_names).length
                && command.arg(1)>=1 && command.arg(1)<=2) {
            name=array(R.array.special_skill_names)[command.arg(0)-1]+" · "+array(R.array.skill_level_labels)[command.arg(1)-1];
            value=String.valueOf(command.arg(2));
        }
        return activity.getString(R.string.batch_value,name,value);
    }

    private EditText add(String text) {
        View row = activity.getLayoutInflater().inflate(R.layout.batch_line,rows,false);
        EditText field = row.findViewById(R.id.batchText);
        TextView preview = row.findViewById(R.id.batchPreview);
        lines.add(field);
        previews.put(field,preview);
        rows.addView(row);
        ((TextView)row.findViewById(R.id.batchIndex)).setText(String.valueOf(lines.size()));
        row.findViewById(R.id.batchRemove).setOnClickListener(v -> {
            lines.remove(field);
            previews.remove(field);
            rows.removeView(row);
            for (int i=0; i<lines.size(); i++)
                ((TextView)rows.getChildAt(i).findViewById(R.id.batchIndex)).setText(String.valueOf(i+1));
            if (lines.isEmpty()) add("");
            updateCount();
        });
        field.setFilters(new android.text.InputFilter[]{(input,start,end,dest,from,to) -> {
            String part=input.subSequence(start,end).toString();
            if (!part.contains("\n") && !part.contains("\r")) return null;
            field.post(() -> { if (pages.current(page)) append(part); });
            return dest.subSequence(from,to);
        }});
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                updateCount();
            }
        });
        field.setText(text);
        return field;
    }

    private boolean importing;
    private SaveDocument.Region targetRegion;
    private void updateCount() {
        if (importing) return;
        int count=0;
        int targetVersion=source.gameVersion();
        targetRegion=source.region();
        for (EditText field : lines) {
            String raw=field.getText().toString().trim();
            TextView preview=previews.get(field);
            if (!raw.isEmpty()) count++;
            try {
                BatchPlan.Command command=raw.isEmpty() ? null : BatchPlan.parseLine(raw,1);
                preview.setText(command==null ? activity.getString(R.string.batch_guide) : describe(command,targetRegion));
                if (command!=null && command.path.equals("1-3"))
                    targetVersion=GameVersions.conversionById(targetRegion,command.arg(0));
                if (command!=null && command.path.equals("2-3-5") && GameVersions.singleRareTicketTrade(targetRegion,targetVersion))
                    preview.append("\n"+activity.getString(R.string.rare_trade_jp_limit));
                preview.setTextColor(activity.getColor(command==null ? R.color.muted : R.color.primary));
                if (command!=null && command.path.equals("1-2")) targetRegion=SaveDocument.Region.values()[command.arg(0)-1];
            } catch (IllegalArgumentException invalid) {
                preview.setText(R.string.batch_invalid);
                preview.setTextColor(activity.getColor(R.color.batch_error));
            }
        }
        status.setText(activity.getString(R.string.batch_count,count));
        run.setEnabled(count>0);
    }

    private void copy() {
        String text=lines.stream().map(v -> v.getText().toString().trim()).filter(s -> !s.isEmpty())
                .collect(Collectors.joining("\n"));
        if (text.isEmpty()) { toast(R.string.batch_empty); return; }
        if (text.length()>BatchPlan.MAX_CHARS) { toast(R.string.batch_limit); return; }
        activity.getSystemService(ClipboardManager.class).setPrimaryClip(
                ClipData.newPlainText(activity.getString(R.string.batch_title),text));
        toast(R.string.copied_to_clipboard);
    }

    private String script() {
        return lines.stream().map(v -> v.getText().toString()).collect(Collectors.joining("\n"));
    }

    private void paste() {
        ClipData clip = activity.getSystemService(ClipboardManager.class).getPrimaryClip();
        StringBuilder text=new StringBuilder();
        for (int i=0; clip!=null && i<clip.getItemCount(); i++) {
            CharSequence part=clip.getItemAt(i).getText();
            if (part==null) continue;
            if (text.length()>0) text.append('\n');
            if (part.length()>BatchPlan.MAX_CHARS-text.length()) { toast(R.string.batch_limit); return; }
            text.append(part);
        }
        if (text.toString().trim().isEmpty()) { toast(R.string.batch_empty); return; }
        append(text.toString());
    }

    private void append(String text) {
        String[] incoming = Arrays.stream(text.split("[\\r\\n]+")).map(String::trim)
                .filter(s -> !s.isEmpty()).toArray(String[]::new);
        if (incoming.length==0) return;
        EditText last = lines.get(lines.size()-1);
        boolean replace = last.length()==0;
        if (lines.size()+incoming.length-(replace ? 1 : 0)>BatchPlan.MAX_LINES
                || script().length()+text.length()+(replace ? 0 : 1)>BatchPlan.MAX_CHARS) {
            toast(R.string.batch_limit);
            return;
        }
        if (!pages.current(page)) pages.returnTo(page);
        importing=true;
        for (String raw : incoming) {
            if (replace) { last.setText(raw); replace=false; }
            else last=add(raw);
        }
        importing=false;
        updateCount();
        EditText target=last;
        target.post(() -> target.requestRectangleOnScreen(new android.graphics.Rect(0,0,target.getWidth(),target.getHeight())));
    }

    private void choose() { chooseMenu(""); }

    private void chooseMenu(String path) {
        String prefix=path.isEmpty() ? "" : path+"-";
        java.util.TreeSet<String> children=new java.util.TreeSet<>();
        for (String key : actions.keySet()) {
            if (!key.startsWith(prefix)) continue;
            int end=key.indexOf('-',prefix.length());
            children.add(end<0 ? key : key.substring(0,end));
        }
        if (path.equals("3-1")) children.add("3-1-1");
        String[] paths=children.toArray(new String[0]);
        String[] names=children.stream().map(this::label).toArray(String[]::new);
        pages.menu(path.isEmpty()?activity.getString(R.string.batch_pick):label(path),names,paths,index -> {
            String child=paths[index];
            if (child.equals("3-1-1")) {
                CatPicker.show(activity,pages,source,normalize,
                        (id,name) -> chooseCats(new int[]{id},name),
                        (ids,titles) -> chooseCats(ids,activity.getString(R.string.cat_batch_selection,ids.length)));
            } else if (child.equals("4-2-4")) chooseOutbreak();
            else if (actions.containsKey(child)) chooseAction(actions.get(child));
            else chooseMenu(child);
        });
    }

    private void chooseOutbreak() {
        String[] chapters = new String[source.outbreakChapterCount()];
        for (int i=0;i<chapters.length;i++)
            chapters[i]=activity.getString(R.string.outbreak_chapter_row,source.outbreakChapterId(i),source.outbreakStageCount(i));
        pages.menu(R.string.outbreak_chapter_label,chapters,chapter ->
            pages.menu(chapters[chapter],array(R.array.outbreak_actions),action -> {
                String path="4-2-4-"+(chapter+1)+"-"+(action+1);
                if (action!=0) { append(path); return; }
                String[] stages=new String[source.outbreakStageCount(chapter)];
                for(int i=0;i<stages.length;i++)
                    stages[i]=activity.getString(R.string.outbreak_stage_row,source.outbreakStageId(chapter,i),
                            activity.getString(source.outbreakCleared(chapter,i)?R.string.state_cleared:R.string.state_uncleared));
                pages.menu(R.string.outbreak_stage_label,stages,i -> append(path+"-"+(i+1)));
            }));
    }

    private void chooseAction(Action action) {
        String path=action.path;
        String title=label(path);
        if (path.equals("1-2")) {
            pages.menu(title,array(R.array.transfer_regions),i -> append(path+"-"+(i+1)));
            return;
        }
        if (path.equals("1-3")) {
            int[] versions=GameVersions.conversionTargets(targetRegion);
            String[] titles=new String[versions.length],paths=new String[versions.length];
            for (int i=0;i<versions.length;i++) {
                paths[i]=path+"-"+(versions.length-i);
                titles[i]=MainActivity.formatVersion(versions[i]);
            }
            pages.menu(title,titles,paths,i -> append(paths[i]));
            return;
        }
        Field[] fields=action.fields();
        if (fields.length==0) { append(path); return; }
        int options=switch(path) {
            case "2-5-1" -> R.array.battle_item_names;
            case "2-6-1" -> R.array.catseye_names;
            case "2-6-2-1" -> R.array.catfruit_names;
            case "2-6-3" -> R.array.catamin_names;
            case "2-7-1-4" -> R.array.talent_orb_grades;
            case "3-4-5" -> R.array.special_skill_names;
            default -> 0;
        };
        if (options!=0) {
            String[] names=array(options);
            pages.menu(title,names,i -> {
                String choice=path+"-"+(i+1);
                if (path.equals("3-4-5")) pages.menu(names[i],array(R.array.skill_level_labels),
                        j -> arguments(names[i],choice+"-"+(j+1),new Field[]{Field.VALUE}));
                else arguments(names[i],choice,new Field[]{Field.AMOUNT});
            });
        } else if (fields.length==1 && fields[0]!=Field.SEED) {
            int current=switch(path) {
                case "2-1" -> source.catFood();
                case "2-2" -> source.xp();
                case "2-3-1" -> source.normalTickets();
                case "2-3-2" -> source.rareTickets();
                case "2-3-3" -> source.platinumTickets();
                case "2-3-4" -> source.legendTickets();
                case "2-4-1" -> source.platinumShards();
                case "2-4-2" -> source.np();
                case "2-4-3" -> source.leadership();
                default -> -1;
            };
            if (current>=0) number(title,current,path);
            else arguments(title,path,fields);
        } else arguments(title,path,fields);
    }

    private String hint(Field field) {
        if (field.name().startsWith("HELPER"))
            return array(R.array.gamatoto_helper_rarities)[field.ordinal()-Field.HELPER1.ordinal()];
        return activity.getString(switch(field) {
            case ROW -> R.string.batch_row_number;
            case ID -> R.string.batch_game_id;
            case AMOUNT -> R.string.batch_quantity;
            case MINUTES -> R.string.batch_minutes;
            case CHAPTER -> R.string.batch_chapter;
            case STAGE -> R.string.stage_id_label;
            case STAR -> R.string.star_id_label;
            case GRADE -> R.string.batch_grade;
            case FIRST -> R.string.batch_first;
            case LAST -> R.string.batch_last;
            case CROWNS -> R.string.batch_crowns;
            case CLEARS -> R.string.batch_count_hint;
            case HOURS -> R.string.playtime_hours_label;
            case MIN -> R.string.playtime_minutes_label;
            case SEC -> R.string.playtime_seconds_label;
            case CAT -> R.string.cat_id_label;
            case MAP -> R.string.map_id_label;
            case PART -> R.string.batch_part;
            case PROGRESS -> R.string.aku_progress_label;
            case LEVEL -> R.string.batch_level;
            case PLUS -> R.string.cat_batch_plus;
            default -> R.string.batch_value_hint;
        });
    }

    private void arguments(String title,String path,Field[] fields) {
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout form=new LinearLayout(activity);
        int pad=Math.round(20*activity.getResources().getDisplayMetrics().density);
        form.setPadding(pad,0,pad,0);
        form.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(form);
        EditText[] inputs=new EditText[fields.length];
        for (int i=0;i<fields.length;i++) {
            EditText field=new EditText(activity);
            inputs[i]=field;
            field.setHint(hint(fields[i]));
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            form.addView(field);
        }
        AlertDialog dialog=new AppDialog(activity).setTitle(title).setView(scroll)
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.batch_append,null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            StringBuilder text=new StringBuilder(path);
            for (EditText field : inputs) {
                if (field.length()==0) { field.setError(activity.getString(R.string.invalid_number)); return; }
                text.append(' ').append(field.getText());
            }
            try {
                BatchPlan.parseLine(text.toString(),1);
                dialog.dismiss();
                append(text.toString());
            } catch (BatchPlan.Failure invalid) { inputs[0].setError(activity.getString(R.string.batch_invalid)); }
        });
    }

    private void chooseCats(int[] ids, String title) {
        String target = ids.length==1 ? String.valueOf(ids[0]) :
                Arrays.stream(ids).mapToObj(String::valueOf).collect(Collectors.joining(",","(",")"));
        String prefix = "3-1-1-"+target;
        String[] actions = array(R.array.cat_batch_actions);
        pages.menu(title,actions,i -> {
            if (i==0) new AppDialog(activity).setTitle(actions[i])
                    .setItems(new String[]{activity.getString(R.string.yes),activity.getString(R.string.no)},
                            (d,k) -> append(prefix+(ids.length==1 ? "" : "-1")+" "+(k==0)))
                    .setNegativeButton(android.R.string.cancel,null).show();
            else if (i==1) number(actions[i],source.catBaseLevel(ids[0]),prefix+"-2");
            else if (i==2) number(actions[i],source.catPlusLevel(ids[0]),prefix+"-3");
            else if (i==4) append(prefix+"-5");
            else new AppDialog(activity).setTitle(actions[i]).setItems(R.array.cat_form_stages,
                    (d,k) -> append(prefix+"-4 "+k)).setNegativeButton(android.R.string.cancel,null).show();
        });
    }

    private void number(String title,int current,String path) {
        NumberEditor.show(activity,title,current,0,v -> false,"",v -> {
            String text=path+" "+v;
            BatchPlan.parseLine(text,1);
            append(text);
        },error -> toast(R.string.batch_unsupported), R.string.batch_append);
    }

    private void invalid(int line) {
        EditText field=lines.get(line-1);
        field.requestFocus();
        field.setError(activity.getString(R.string.batch_bad,line));
        status.setText(activity.getString(R.string.batch_bad,line));
    }

    private void confirm() {
        String text=script();
        if (text.length()>BatchPlan.MAX_CHARS) { toast(R.string.batch_limit); return; }
        for (int i=0; i<lines.size(); i++) {
            String raw=lines.get(i).getText().toString();
            if (raw.contains("\n") || raw.contains("\r")) { invalid(i+1); return; }
        }
        try {
            BatchPlan plan=BatchPlan.parse(text);
            String warning=activity.getString(R.string.batch_note)+"\n\n"+activity.getString(R.string.batch_age);
            if (plan.hasUpgradeWarning(source)) warning+="\n\n"+activity.getString(R.string.batch_upgrade_warning);
            new AppDialog(activity).setTitle(activity.getString(R.string.batch_confirm,plan.size()))
                    .setMessage(warning).setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(R.string.batch_execute,(d,i) -> execute(plan)).show();
        } catch (BatchPlan.Failure error) { invalid(error.line); }
        catch (RuntimeException error) { toast(R.string.batch_unsupported); }
    }

    private void execute(BatchPlan plan) {
        byte[] snapshot=source.toBytes();
        AlertDialog progress=new AppDialog(activity).setMessage(R.string.batch_working).setCancelable(false).show();
        executor.execute(() -> {
            try {
                SaveDocument result=plan.prepare(snapshot,d -> CatPicker.abnormalSelection(activity,d));
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    if (activity.isDestroyed() || activity.isFinishing() || !pages.current(page)) return;
                    if (!Arrays.equals(snapshot,source.toBytes())) { toast(R.string.batch_unsupported); return; }
                    commit.accept(result);
                });
            } catch (RuntimeException error) {
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    if (activity.isDestroyed() || activity.isFinishing() || !pages.current(page)) return;
                    if (error instanceof BatchPlan.Failure failure) invalid(failure.line);
                    else toast(R.string.batch_unsupported);
                });
            }
        });
    }
}

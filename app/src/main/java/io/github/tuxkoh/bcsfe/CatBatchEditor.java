package io.github.tuxkoh.bcsfe;

import android.text.TextUtils;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import io.github.tuxkoh.bcsfe.core.SaveDocument;
import java.util.Arrays;
import java.util.function.Consumer;

/** Selected-cat UI; mutations and atomicity belong to SaveDocument. */
final class CatBatchEditor {
    private final AppCompatActivity activity;
    private final EditorPages pages;
    private final SaveDocument document;
    private final int[] ids;
    private final String[] names;
    private final Runnable applied;
    private final Consumer<RuntimeException> failed;

    CatBatchEditor(AppCompatActivity activity, EditorPages pages, SaveDocument document, int[] ids, String[] names,
                   Runnable applied, Consumer<RuntimeException> failed) {
        this.pages = pages; this.activity = activity; this.document = document;
        this.ids = ids.clone(); this.names = names.clone();
        this.applied = applied; this.failed = failed;
    }

    void show() {
        String first = TextUtils.join(activity.getString(R.string.cat_batch_separator),
                Arrays.copyOf(names, Math.min(2, names.length)));
        String heading = activity.getString(R.string.cat_batch_title, first, ids.length);
        TextView title = pages.menu(heading, activity.getResources().getTextArray(R.array.cat_batch_actions),
                this::choose).title;
        title.setTextColor(activity.getColor(R.color.primary));
        title.setContentDescription(activity.getString(R.string.cat_batch_show_selection, ids.length));
        title.setOnClickListener(v -> new AppDialog(activity)
                .setTitle(activity.getString(R.string.cat_batch_selection, ids.length))
                .setItems(names, null).setNegativeButton(R.string.close, null).show());
    }

    private void choose(int choice) {
        if (choice == 0) new AppDialog(activity).setTitle(R.string.cat_batch_unlocked)
                .setItems(new String[]{activity.getString(R.string.yes), activity.getString(R.string.no)},
                        (dialog, selected) -> apply(SaveDocument.CatBatchEdit.UNLOCKED, selected == 0 ? 1 : 0))
                .setNegativeButton(R.string.close, null).show();
        else if (choice == 1) level(false);
        else if (choice == 2) level(true);
        else if (choice == 3) new AppDialog(activity).setTitle(R.string.cat_current_form_title)
                .setItems(R.array.cat_form_stages, (dialog, selected) -> apply(SaveDocument.CatBatchEdit.CURRENT_FORM, selected))
                .setNegativeButton(R.string.close, null).show();
        else new AppDialog(activity).setTitle(R.string.cat_reset_title)
                .setMessage(activity.getString(R.string.cat_batch_reset_confirm, ids.length))
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.cat_reset_action, (dialog, which) -> apply(SaveDocument.CatBatchEdit.RESET, 0)).show();
    }

    private void level(boolean plus) {
        int minimum = plus ? 0 : 1;
        int maximum = plus ? Arrays.stream(ids).map(document::catMaxPlusLevel).min().orElse(0) : 60;
        SaveDocument.CatBatchEdit edit = plus ? SaveDocument.CatBatchEdit.PLUS_LEVEL : SaveDocument.CatBatchEdit.BASE_LEVEL;
        int current = plus ? document.catPlusLevel(ids[0]) : document.catBaseLevel(ids[0]);
        NumberEditor.show(activity, activity.getString(plus ? R.string.cat_batch_plus : R.string.cat_batch_base),
                current, 0, value -> value > maximum && value <= (plus ? 65535 : 65536),
                activity.getString(R.string.unsafe_cat_level_warning, minimum, maximum), value -> {
                    if (value < minimum || value > (plus ? 65535 : 65536)) throw new IllegalArgumentException();
                    document.editSelectedCats(ids, edit, value);
                    applied.run();
                }, failed);
    }

    private void apply(SaveDocument.CatBatchEdit edit, int value) {
        try { document.editSelectedCats(ids, edit, value); applied.run(); }
        catch (IllegalArgumentException invalid) { Toast.makeText(activity, R.string.value_out_of_range, Toast.LENGTH_SHORT).show(); }
        catch (RuntimeException error) { failed.accept(error); }
    }

}

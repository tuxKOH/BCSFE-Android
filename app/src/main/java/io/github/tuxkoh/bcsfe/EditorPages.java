package io.github.tuxkoh.bcsfe;

import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Only the current document owns these views. Hidden pages keep their list and input state. */
final class EditorPages {
    private final AppCompatActivity activity;
    private final FrameLayout host;
    private final View workspace;
    private final Consumer<RuntimeException> failed;
    private final ArrayDeque<Page> stack = new ArrayDeque<>();
    private String actionPath;
    private androidx.appcompat.app.AlertDialog classic;
    private FrameLayout dialogBody;
    private TextView dialogTitle;

    static boolean classic(android.content.Context context) {
        return context.getSharedPreferences("interface",0).getBoolean("classic",false);
    }

    private void showClassic(Page page) {
        if (classic == null) {
            dialogBody = new FrameLayout(activity);
            dialogTitle = new TextView(activity);
            dialogTitle.setTextSize(20);
            dialogTitle.setTextColor(activity.getColor(R.color.ink));
            int pad = Math.round(20*activity.getResources().getDisplayMetrics().density);
            dialogTitle.setPadding(pad,pad,pad,pad/2);
            classic = new androidx.appcompat.app.AlertDialog.Builder(activity)
                    .setCustomTitle(dialogTitle).setView(dialogBody)
                    .setNegativeButton(R.string.back,null).setPositiveButton(R.string.close,null)
                    .setOnCancelListener(d -> clear()).show();
            classic.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v -> back());
            classic.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> clear());
            classic.getOnBackPressedDispatcher().addCallback(new OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() { back(); }
            });
        }
        dialogTitle.setText(page.title.getText());
        dialogTitle.setOnClickListener(v -> page.title.performClick());
        dialogBody.removeAllViews();
        dialogBody.addView(page.body, -1, page.body instanceof ListView ? -2 : -1);
        classic.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        classic.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        int height = (int)(activity.getResources().getDisplayMetrics().heightPixels*.80);
        if (page.body instanceof ListView) height = -2;
        classic.getWindow().setLayout(-1,height);
    }


    String currentPath() {
        if (actionPath != null) return actionPath;
        return stack.isEmpty() ? "" : stack.peek().path;
    }
    private final OnBackPressedCallback callback = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { back(); }
    };

    static final class Page {
        final View root;
        View body;
        final TextView title;
        final String path;
        Runnable onReturn;
        MenuRows adapter;
        ListView list;
        void refresh() { if (adapter != null) adapter.notifyDataSetChanged(); }
        BooleanSupplier interceptBack;
        Page(View root, String path) {
            this.root = root;
            this.path = path;
            title = root.findViewById(R.id.pageTitle);
        }
    }

    EditorPages(AppCompatActivity activity, Consumer<RuntimeException> failed) {
        this.activity = activity;
        this.failed = failed;
        host = activity.findViewById(R.id.editorPages);
        workspace = activity.findViewById(R.id.mainWorkspace);
        activity.getOnBackPressedDispatcher().addCallback(activity, callback);
    }

    void select(String path, Runnable action) {
        String previous = actionPath;
        actionPath = path;
        try { action.run(); }
        catch (RuntimeException error) { failed.accept(error); }
        finally { actionPath = previous; }
    }

    private void hideKeyboard() {
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(host.getWindowToken(), 0);
    }

    Page push(String title, View body) {
        Page parent = stack.peek();
        String path = currentPath();
        View root = activity.getLayoutInflater().inflate(R.layout.editor_page, host, false);
        Page page = new Page(root, path);
        page.title.setText(title);
        TextView trail = root.findViewById(R.id.pagePath);
        String context = parent == null ? activity.getString(R.string.editor_areas) : parent.title.getText().toString();
        trail.setText(activity.getString(R.string.editor_page_path, path, context));
        root.findViewById(R.id.pageBack).setOnClickListener(v -> back());
        root.findViewById(R.id.pageClose).setOnClickListener(v -> clear());
        page.body = body;
        if (classic(activity)) {
            hideKeyboard();
            stack.push(page);
            showClassic(page);
            return page;
        }
        ((FrameLayout) root.findViewById(R.id.pageBody)).addView(body, -1, -1);
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(root, title);
        hideKeyboard();
        if (parent != null) parent.root.setVisibility(View.GONE);
        workspace.setVisibility(View.GONE);
        host.setVisibility(View.VISIBLE);
        host.addView(root);
        stack.push(page);
        callback.setEnabled(true);
        enter(root, 1);
        root.requestFocus();
        return page;
    }

    private void enter(View root, int direction) {
        root.animate().cancel();
        root.setTranslationX(direction * 28 * root.getResources().getDisplayMetrics().density);
        root.setAlpha(.65f);
        root.animate().translationX(0).alpha(1).setDuration(180)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    boolean current(Page page) { return stack.peek() == page; }

    void returnTo(Page page) {
        if (!stack.contains(page)) return;
        hideKeyboard();
        while (stack.peek() != page) host.removeView(stack.pop().root);
        if (classic != null) { showClassic(page); return; }
        page.root.setVisibility(View.VISIBLE);
        enter(page.root, -1);
        page.root.requestFocus();
    }

    void clear() {
        if (stack.isEmpty()) return;
        hideKeyboard();
        stack.clear();
        if (classic != null) {
            classic.dismiss();
            classic = null;
            dialogBody = null;
            dialogTitle = null;
        }
        host.removeAllViews();
        host.setVisibility(View.GONE);
        workspace.setVisibility(View.VISIBLE);
        callback.setEnabled(false);
    }

    boolean back() {
        Page current = stack.peek();
        if (current == null) return false;
        if (current.interceptBack != null && current.interceptBack.getAsBoolean()) return true;
        if (stack.size() == 1) clear();
        else {
            hideKeyboard();
            host.removeView(stack.pop().root);
            Page parent = stack.peek();
            if (classic != null) showClassic(parent);
            parent.root.setVisibility(View.VISIBLE);
            enter(parent.root, -1);
            parent.root.requestFocus();
            if (parent.onReturn != null) select(parent.path, parent.onReturn);
        }
        return true;
    }

    void highlightPath(String path) {
        Page page = stack.peek();
        if (page == null || page.adapter == null) return;
        String[] paths = page.adapter.paths;
        if (paths == null) highlight(Integer.parseInt(path.substring(path.lastIndexOf('-')+1))-1);
        else highlight(java.util.Arrays.asList(paths).indexOf(path));
    }

    void highlight(int position) {
        Page page = stack.peek();
        if (page == null || page.adapter == null || position<0 || position>=page.adapter.getCount()) return;
        page.adapter.highlighted = position;
        page.refresh();
        page.list.setSelection(position);
        page.list.post(() -> {
            View row = page.list.getChildAt(position-page.list.getFirstVisiblePosition());
            if (row == null || !current(page)) return;
            row.setAlpha(.4f);
            row.animate().alpha(1).setDuration(380).start();
        });
    }

    void refresh() {
        Page page = stack.peek();
        if (page != null && page.onReturn != null) select(page.path, page.onReturn);
    }

    void liveMenu(int title, Supplier<String[]> read, IntConsumer click) {
        liveMenu(activity.getString(title), read, click);
    }

    void liveMenu(String title, Supplier<String[]> read, IntConsumer click) {
        MenuRows rows = new MenuRows(read.get());
        Page page = menu(title, rows, click);
        page.onReturn = () -> {
            rows.items = read.get();
            page.refresh();
        };
    }

    Page menu(int title, CharSequence[] items, IntConsumer click) {
        return menu(activity.getString(title), items, click);
    }

    Page menu(String title, CharSequence[] items, IntConsumer click) {
        return menu(title, new MenuRows(items), click);
    }

    Page menu(String title, String[] items, String[] paths, IntConsumer click) {
        MenuRows rows = new MenuRows(items);
        rows.paths = paths;
        return menu(title, rows, click);
    }

    private final class MenuRows extends BaseAdapter {
        String[] paths;
        int highlighted = -1;
        CharSequence[] items;
        MenuRows(CharSequence[] items) { this.items = items; }
        public int getCount() { return items.length; }
        public CharSequence getItem(int i) { return items[i]; }
        public long getItemId(int i) { return i + 1; }
        public View getView(int i, View row, ViewGroup parent) {
            if (classic(activity)) {
                TextView text = row instanceof TextView ? (TextView) row :
                        (TextView)activity.getLayoutInflater().inflate(android.R.layout.simple_list_item_1,parent,false);
                text.setSingleLine(false);
                text.setText(android.text.TextUtils.concat(paths == null ?
                        activity.getString(R.string.option_number,i+1) : paths[i]+"  ",items[i]));
                text.setBackgroundColor(activity.getColor(i==highlighted ? R.color.surface_tint : R.color.surface));
                return text;
            }
            if (row == null) row = activity.getLayoutInflater().inflate(R.layout.row_editor_item, parent, false);
            ((TextView) row.findViewById(R.id.rowIndex)).setText(paths == null ? String.valueOf(i + 1) : paths[i]);
            ((TextView) row.findViewById(R.id.rowTitle)).setText(items[i]);
            row.findViewById(R.id.rowMeta).setVisibility(View.GONE);
            com.google.android.material.card.MaterialCardView card =
                    (com.google.android.material.card.MaterialCardView) row;
            card.setCardBackgroundColor(activity.getColor(i==highlighted ? R.color.surface_tint : R.color.surface));
            card.setStrokeColor(activity.getColor(i==highlighted ? R.color.primary : R.color.divider));
            card.setStrokeWidth(Math.round((i==highlighted ? 2 : 1)*activity.getResources().getDisplayMetrics().density));
            return row;
        }
    }

    private Page menu(String title, MenuRows rows, IntConsumer click) {
        ListView list = new ListView(activity);
        int gap = Math.round(8 * activity.getResources().getDisplayMetrics().density);
        if (classic(activity)) gap=0;
        list.setPadding(2 * gap, 2 * gap, 2 * gap, 2 * gap);
        list.setClipToPadding(false);
        list.setDivider(null);
        list.setDividerHeight(gap);
        list.setAdapter(rows);
        Page page = push(title, list);
        page.adapter = rows;
        page.list = list;
        list.setOnItemClickListener((parent, row, i, id) -> {
            if (stack.peek() == page) select(rows.paths == null ? page.path + "-" + (i + 1) : rows.paths[i], () -> click.accept(i));
        });
        return page;
    }
}

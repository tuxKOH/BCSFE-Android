package io.github.tuxkoh.bcsfe;

import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Display one-based option IDs without changing the source labels or callback indices. */
final class AppDialog extends MaterialAlertDialogBuilder {
    AppDialog(Context context) { super(context); }

    static CharSequence option(Context context, int id, CharSequence label) {
        return TextUtils.concat(context.getString(R.string.option_number, id), label);
    }

    private CharSequence[] numbered(CharSequence[] labels) {
        CharSequence[] rows = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++)
            rows[i] = option(getContext(), i + 1, labels[i]);
        return rows;
    }

    @Override public MaterialAlertDialogBuilder setItems(int labels, DialogInterface.OnClickListener click) {
        return setItems(getContext().getResources().getTextArray(labels), click);
    }

    @Override public MaterialAlertDialogBuilder setItems(CharSequence[] labels, DialogInterface.OnClickListener click) {
        return super.setItems(numbered(labels), click);
    }

    @Override public MaterialAlertDialogBuilder setSingleChoiceItems(int labels, int checked, DialogInterface.OnClickListener click) {
        return setSingleChoiceItems(getContext().getResources().getTextArray(labels), checked, click);
    }

    @Override public MaterialAlertDialogBuilder setSingleChoiceItems(CharSequence[] labels, int checked, DialogInterface.OnClickListener click) {
        return super.setSingleChoiceItems(numbered(labels), checked, click);
    }
}

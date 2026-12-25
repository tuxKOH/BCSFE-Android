package io.github.tuxkoh.bcsfe;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/** A numeric edit stays open until the document accepts it or the user cancels. */
final class NumberEditor {
    private NumberEditor() {}

    static void show(Context context, String label, int current, int hint,
                     IntPredicate risky, String warning, IntConsumer change, Consumer<RuntimeException> failed) {
        show(context,label,current,hint,risky,warning,change,failed,R.string.apply_number);
    }

    static void show(Context context, String label, int current, int hint,
                     IntPredicate risky, String warning, IntConsumer change, Consumer<RuntimeException> failed,
                     int positive) {
        View body = LayoutInflater.from(context).inflate(R.layout.editor_number, null);
        TextView summary = body.findViewById(R.id.currentNumber);
        summary.setText(context.getString(R.string.current_number, current));
        EditText input = body.findViewById(R.id.numberValue);
        input.setText(String.valueOf(current));
        input.setContentDescription(label);
        body.findViewById(R.id.decrease).setOnClickListener(v -> step(input, -1));
        body.findViewById(R.id.increase).setOnClickListener(v -> step(input, 1));
        boolean classic=EditorPages.classic(context);
        if (classic) {
            body.findViewById(R.id.decrease).setVisibility(View.GONE);
            body.findViewById(R.id.increase).setVisibility(View.GONE);
            summary.setVisibility(View.GONE);
            input.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
            input.setTextSize(18);
        }
        AlertDialog.Builder builder=classic ? new AlertDialog.Builder(context) : new AppDialog(context);
        AlertDialog dialog = builder.setTitle(label).setView(body)
                .setMessage(hint == 0 ? null : context.getString(hint))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(positive, null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
        View apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        apply.setOnClickListener(v -> {
            final int value;
            try { value = Integer.parseInt(input.getText().toString().trim()); }
            catch (NumberFormatException error) { input.setError(context.getString(R.string.invalid_number)); return; }
            Runnable commit = () -> {
                try { change.accept(value); dialog.dismiss(); }
                catch (IllegalArgumentException invalid) { input.setError(context.getString(R.string.value_out_of_range)); }
                catch (RuntimeException error) { failed.accept(error); }
            };
            if (risky.test(value)) {
                new AppDialog(context).setMessage(warning)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.execute_anyway, (d, which) -> commit.run()).show();
            } else commit.run();
        });
        input.setOnEditorActionListener((v, action, event) -> action == EditorInfo.IME_ACTION_DONE && apply.performClick());
        input.requestFocus();
        input.selectAll();
    }

    private static void step(EditText input, int delta) {
        try {
            int next = Math.addExact(Integer.parseInt(input.getText().toString().trim()), delta);
            input.setText(String.valueOf(next));
            input.setSelection(input.length());
        } catch (NumberFormatException | ArithmeticException invalid) {
            input.setError(input.getContext().getString(R.string.invalid_number));
        }
    }
}

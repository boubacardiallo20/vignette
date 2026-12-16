package fr.carnet.vocal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.util.function.Consumer;

/** Ce que partagent les écrans. */
final class Ui {
    private Ui() {
    }

    static Store store(Context context) {
        return new Store(context.getFilesDir(), context.getString(R.string.default_book));
    }

    static String count(Context context, int plural, int n) {
        return context.getResources().getQuantityString(plural, n, n);
    }

    /** 65 000 ms donnent « 1:05 ». */
    static String duration(long millis) {
        long seconds = Math.max(0, Math.round(millis / 1000.0));
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** Demande un texte. Une réponse vide est rendue telle quelle. */
    static void ask(Activity activity, int title, String current, boolean long_, Consumer<String> done) {
        EditText field = new EditText(activity);
        field.setText(current);
        field.setSelection(field.length());
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (long_ ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (long_) field.setMaxLines(8);
        FrameLayout frame = new FrameLayout(activity);
        int side = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        frame.setPadding(side, side / 2, side, 0);
        frame.addView(field);
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(frame)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> done.accept(field.getText().toString().trim()))
                .show();
        field.requestFocus();
    }
}

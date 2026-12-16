package fr.vignette.photos;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Les dossiers, le choix des photos et l'ajout du widget. */
public class MainActivity extends Activity {
    private static final int REQUEST_FOLDER = 1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        findViewById(R.id.choose).setOnClickListener(v -> chooseFolder());
        findViewById(R.id.pick).setOnClickListener(v -> startActivity(new Intent(this, PickActivity.class)));
        findViewById(R.id.pin).setOnClickListener(v -> pinWidget());
        findViewById(R.id.refresh).setOnClickListener(v -> PhotoWidget.refreshAll(this));
        showFolders();
    }

    private void chooseFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_FOLDER);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_file_app, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_FOLDER || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        PhotoStore.addFolder(this, tree);
        showFolders();
        PhotoWidget.refreshAll(this);
    }

    private void askToRemove(Uri tree) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.remove_title, name(tree)))
                .setMessage(R.string.remove_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.remove, (dialog, which) -> remove(tree))
                .show();
    }

    private void remove(Uri tree) {
        PhotoStore.removeFolder(this, tree);
        try {
            getContentResolver().releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            // l'accès avait déjà été retiré
        }
        showFolders();
        PhotoWidget.refreshAll(this);
    }

    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported()
                || !manager.requestPinAppWidget(new ComponentName(this, PhotoWidget.class), null, null)) {
            Toast.makeText(this, R.string.add_by_hand, Toast.LENGTH_LONG).show();
        }
    }

    private void showFolders() {
        List<Uri> folders = PhotoStore.folders(this);
        ViewGroup list = findViewById(R.id.folders);
        list.removeAllViews();
        for (Uri tree : folders) {
            View row = getLayoutInflater().inflate(R.layout.folder_row, list, false);
            TextView name = row.findViewById(R.id.folder_name);
            name.setText(name(tree));
            View remove = row.findViewById(R.id.folder_remove);
            remove.setContentDescription(getString(R.string.remove_named, name(tree)));
            remove.setOnClickListener(v -> askToRemove(tree));
            list.addView(row);
        }
        findViewById(R.id.no_folder).setVisibility(folders.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.pick).setEnabled(!folders.isEmpty());
    }

    /** « DCIM/Camera » pour « primary:DCIM/Camera ». */
    private static String name(Uri tree) {
        String id = DocumentsContract.getTreeDocumentId(tree);
        String path = id.substring(id.indexOf(':') + 1);
        return path.isEmpty() ? id : path;
    }
}

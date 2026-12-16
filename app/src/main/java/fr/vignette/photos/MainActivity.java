package fr.vignette.photos;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.TextView;
import android.widget.Toast;

/** Choix du dossier et ajout du widget. */
public class MainActivity extends Activity {
    private static final int REQUEST_FOLDER = 1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        findViewById(R.id.choose).setOnClickListener(v -> chooseFolder());
        findViewById(R.id.pin).setOnClickListener(v -> pinWidget());
        findViewById(R.id.refresh).setOnClickListener(v -> PhotoWidget.refreshAll(this));
        showFolder();
    }

    private void chooseFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_FOLDER);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.folder_none, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_FOLDER || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        Uri old = PhotoStore.folder(this);
        getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (old != null && !old.equals(tree)) {
            try {
                getContentResolver().releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException e) {
                // l'accès avait déjà été retiré
            }
        }
        PhotoStore.setFolder(this, tree);
        showFolder();
        PhotoWidget.refreshAll(this);
    }

    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported()
                || !manager.requestPinAppWidget(new ComponentName(this, PhotoWidget.class), null, null)) {
            Toast.makeText(this, R.string.add_by_hand, Toast.LENGTH_LONG).show();
        }
    }

    private void showFolder() {
        Uri tree = PhotoStore.folder(this);
        TextView view = findViewById(R.id.folder);
        if (tree == null) {
            view.setText(R.string.folder_none);
        } else {
            String id = DocumentsContract.getTreeDocumentId(tree); // par exemple « primary:DCIM/Camera »
            view.setText(getString(R.string.folder_chosen, id.substring(id.indexOf(':') + 1)));
        }
    }
}

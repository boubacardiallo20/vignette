package fr.vignette.photos;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.IOException;

/** La photo en plein écran. Un appui la ferme, un bouton la retire du widget. */
public class ViewerActivity extends Activity {
    private static final double MAX_PIXELS = 2400 * 1800;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_viewer);
        ImageView view = findViewById(R.id.full_photo);
        view.setOnClickListener(v -> finish());

        Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        findViewById(R.id.hide).setOnClickListener(v -> {
            PhotoStore.show(this, PhotoStore.key(uri), false);
            PhotoWidget.refreshAll(this);
            Toast.makeText(this, R.string.hidden, Toast.LENGTH_LONG).show();
            finish();
        });
        new Thread(() -> {
            try {
                Bitmap bitmap = PhotoStore.load(this, uri, MAX_PIXELS);
                runOnUiThread(() -> view.setImageBitmap(bitmap));
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    Toast.makeText(this, R.string.photo_unreadable, Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        }).start();
    }
}

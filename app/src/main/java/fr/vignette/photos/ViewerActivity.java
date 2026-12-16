package fr.vignette.photos;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.IOException;

/** La photo en plein écran. Un appui la ferme. */
public class ViewerActivity extends Activity {
    private static final double MAX_PIXELS = 2400 * 1800;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ImageView view = new ImageView(this);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setContentDescription(getString(R.string.photo));
        view.setOnClickListener(v -> finish());
        setContentView(view);

        Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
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

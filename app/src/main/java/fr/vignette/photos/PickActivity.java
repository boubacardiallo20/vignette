package fr.vignette.photos;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.Size;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** La grille des photos : un appui coche ou décoche une photo. */
public class PickActivity extends Activity {
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final LruCache<String, Bitmap> thumbnails = new LruCache<String, Bitmap>(32 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap bitmap) {
            return bitmap.getByteCount();
        }
    };
    private final PhotoAdapter adapter = new PhotoAdapter();
    private List<PhotoStore.Photo> photos = new ArrayList<>();
    private PhotoStore.Choice choice;
    private TextView count;
    private int cell;
    private boolean changed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_pick);
        choice = PhotoStore.choice(this);
        count = findViewById(R.id.count);

        DisplayMetrics screen = getResources().getDisplayMetrics();
        int columns = Math.max(3, (int) (screen.widthPixels / (130 * screen.density)));
        cell = screen.widthPixels / columns;
        GridView grid = findViewById(R.id.grid);
        grid.setNumColumns(columns);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            PhotoStore.Photo photo = photos.get(position);
            PhotoStore.show(this, photo.key(), !choice.shows(photo));
            choiceChanged();
        });
        findViewById(R.id.all).setOnClickListener(v -> {
            PhotoStore.showAll(this, true);
            choiceChanged();
        });
        findViewById(R.id.none).setOnClickListener(v -> {
            PhotoStore.showAll(this, false);
            choiceChanged();
        });

        count.setText(R.string.searching);
        workers.execute(() -> {
            List<PhotoStore.Photo> found = PhotoStore.all(this);
            runOnUiThread(() -> {
                photos = found;
                showCount();
                adapter.notifyDataSetChanged();
            });
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (changed) PhotoWidget.refreshAll(this);
        changed = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        workers.shutdownNow();
    }

    private void choiceChanged() {
        changed = true;
        choice = PhotoStore.choice(this);
        showCount();
        adapter.notifyDataSetChanged();
    }

    private void showCount() {
        int shown = 0;
        for (PhotoStore.Photo photo : photos) if (choice.shows(photo)) shown++;
        count.setText(photos.isEmpty() ? getString(R.string.no_photo) : getString(R.string.count, shown, photos.size()));
    }

    private final class PhotoAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return photos.size();
        }

        @Override
        public Object getItem(int position) {
            return photos.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View old, ViewGroup parent) {
            View view = old != null ? old : getLayoutInflater().inflate(R.layout.pick_item, parent, false);
            view.getLayoutParams().height = cell;
            PhotoStore.Photo photo = photos.get(position);
            boolean shown = choice.shows(photo);
            ImageView image = view.findViewById(R.id.thumbnail);
            image.setAlpha(shown ? 1f : 0.35f);
            view.findViewById(R.id.check).setVisibility(shown ? View.VISIBLE : View.GONE);
            view.setContentDescription(getString(shown ? R.string.photo_shown : R.string.photo_hidden, PhotoStore.fileDate(photo)));

            String key = photo.key();
            image.setTag(key);
            Bitmap ready = thumbnails.get(key);
            image.setImageBitmap(ready);
            if (ready == null) workers.execute(() -> loadThumbnail(photo, key, image));
            return view;
        }
    }

    private void loadThumbnail(PhotoStore.Photo photo, String key, ImageView image) {
        if (!key.equals(image.getTag())) return; // la case montre déjà une autre photo
        try {
            Bitmap bitmap;
            try {
                bitmap = getContentResolver().loadThumbnail(photo.uri, new Size(cell, cell), null);
            } catch (IOException | RuntimeException e) {
                bitmap = PhotoStore.load(this, photo.uri, (double) cell * cell * 2);
            }
            Bitmap loaded = bitmap;
            thumbnails.put(key, loaded);
            runOnUiThread(() -> {
                if (key.equals(image.getTag())) image.setImageBitmap(loaded);
            });
        } catch (IOException | RuntimeException e) {
            // photo illisible : la case reste grise
        }
    }
}

package fr.ciel.meteo;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.time.Instant;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Les prévisions d'une ville, et le choix des villes. */
public class MainActivity extends Activity {
    static final String EXTRA_PLACE = "place";
    private static final int REQUEST_LOCATION = 1;
    private static final int[] GROUNDS = {R.drawable.ground_day, R.drawable.ground_night, R.drawable.ground_grey};
    private static final int[] TOPS = {R.color.day_top, R.color.night_top, R.color.grey_top};
    private static final int[] BOTTOMS = {R.color.day_bottom, R.color.night_bottom, R.color.grey_bottom};
    private static final int HOURS = 24;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Store store;
    private boolean failed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        store = new Store(this);
        findViewById(R.id.choose).setOnClickListener(v -> choose());
        findViewById(R.id.add).setOnClickListener(v -> askPlace());
        findViewById(R.id.here).setOnClickListener(v -> usePosition());
        findViewById(R.id.remove).setOnClickListener(v -> {
            Place place = shown();
            if (place == null) return;
            store.remove(place.id);
            changed();
        });
        findViewById(R.id.pin).setOnClickListener(v -> pinWidget());
        findViewById(R.id.source).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/")));
            } catch (ActivityNotFoundException e) {
                toast(R.string.source);
            }
        });
        showPlaceOf(getIntent());
        // Premier lancement : trouver la ville tout de suite, puis proposer le widget.
        if (state == null && store.places().isEmpty()) usePosition();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showPlaceOf(intent);
    }

    private void showPlaceOf(Intent intent) {
        String id = intent.getStringExtra(EXTRA_PLACE);
        if (id != null) store.setShown(id);
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (Place place : store.places()) if (place.id.equals(Place.HERE) && allowed()) findPosition(false);
        changed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }

    private Place shown() {
        List<Place> places = store.places();
        for (Place place : places) if (place.id.equals(store.shown())) return place;
        return places.isEmpty() ? null : places.get(0);
    }

    /** Affiche ce que l'on a, puis va chercher le reste. */
    private void changed() {
        show();
        SkyWidget.renderAll(this);
        background(() -> {
            boolean complete = UpdateJob.update(this);
            onScreen(() -> {
                failed = !complete;
                show();
                SkyWidget.renderAll(this);
            });
        });
    }

    private void background(Runnable work) {
        if (!worker.isShutdown()) worker.execute(work);
    }

    private void onScreen(Runnable work) {
        runOnUiThread(() -> {
            if (!isDestroyed()) work.run();
        });
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // Affichage

    private void setText(View parent, int id, String text) {
        TextView view = parent.findViewById(id);
        view.setText(text);
    }

    private void show() {
        View ground = findViewById(R.id.ground);
        ViewGroup hours = findViewById(R.id.hours);
        ViewGroup days = findViewById(R.id.days);
        hours.removeAllViews();
        days.removeAllViews();
        Place place = shown();
        Forecast forecast = place == null ? null : store.forecast(place.id);
        Instant now = Instant.now();
        boolean known = forecast != null && !forecast.over(now);

        setText(ground, R.id.choose, place == null ? getString(R.string.choose_place) : place.name + "  \u25BE");
        findViewById(R.id.remove).setVisibility(place == null ? View.GONE : View.VISIBLE);
        ImageView icon = findViewById(R.id.icon);
        icon.setVisibility(known ? View.VISIBLE : View.INVISIBLE);
        setText(ground, R.id.temp, known ? Texts.degrees(this, forecast.tempNow(now)) : "");
        setText(ground, R.id.details, "");
        int mood = known ? Texts.mood(forecast, now) : 1;
        ground.setBackgroundResource(GROUNDS[mood]);
        getWindow().setStatusBarColor(getColor(TOPS[mood]));
        getWindow().setNavigationBarColor(getColor(BOTTOMS[mood]));
        if (!known) {
            setText(ground, R.id.phrase, getString(place == null ? R.string.choose_hint : failed ? R.string.no_network : R.string.loading));
            return;
        }
        Forecast.Sky sky = forecast.skyNow(now);
        icon.setImageResource(Texts.icon(sky, forecast.lightNow(now)));
        icon.setContentDescription(Texts.sky(this, sky));
        setText(ground, R.id.phrase, Texts.phrase(this, forecast, now));
        if (forecast.fresh(now)) {
            setText(ground, R.id.details, getString(R.string.details, Math.round(forecast.feels()), Math.round(forecast.wind())));
        }

        int first = forecast.hour(now);
        for (int i = first; i < first + HOURS && i < forecast.hours.length; i++) {
            View view = getLayoutInflater().inflate(R.layout.hour, hours, false);
            setText(view, R.id.hour, i == first ? getString(R.string.now) : getString(R.string.hour, forecast.hours[i].getHour()));
            Forecast.Sky hourSky = Forecast.sky(forecast.hourCode[i]);
            ImageView hourIcon = view.findViewById(R.id.hour_icon);
            hourIcon.setImageResource(Texts.icon(hourSky, forecast.hourDay[i]));
            hourIcon.setContentDescription(Texts.sky(this, hourSky));
            setText(view, R.id.hour_temp, Texts.degrees(this, forecast.hourTemp[i]));
            // Le service donne le risque de l'heure qui précède : celui de 17 h à 18 h est rangé à 18 h.
            setText(view, R.id.hour_rain, i + 1 < forecast.hours.length ? Texts.chance(this, forecast.hourChance[i + 1]) : "");
            hours.addView(view);
        }
        int today = forecast.day(now);
        for (int i = today; i < forecast.days.length; i++) {
            View view = getLayoutInflater().inflate(R.layout.day, days, false);
            Forecast.Sky daySky = Forecast.sky(forecast.dayCode[i]);
            setText(view, R.id.day_name, i == today ? getString(R.string.today) : Texts.day(forecast.days[i], TextStyle.FULL));
            setText(view, R.id.day_rain, Texts.chance(this, forecast.dayChance[i]));
            ImageView dayIcon = view.findViewById(R.id.day_icon);
            dayIcon.setImageResource(Texts.icon(daySky, true));
            dayIcon.setContentDescription(Texts.sky(this, daySky));
            setText(view, R.id.day_temps, Texts.maxMin(this, forecast, i));
            days.addView(view);
        }
    }

    // Villes

    private void choose() {
        List<Place> places = store.places();
        if (places.isEmpty()) {
            askPlace();
            return;
        }
        String[] names = new String[places.size() + 1];
        for (int i = 0; i < places.size(); i++) names[i] = places.get(i).name;
        names[places.size()] = getString(R.string.add_place);
        new AlertDialog.Builder(this).setItems(names, (dialog, which) -> {
            if (which == places.size()) {
                askPlace();
                return;
            }
            store.setShown(places.get(which).id);
            show();
        }).show();
    }

    private void askPlace() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setHint(R.string.place_name);
        field.setSingleLine();
        FrameLayout frame = new FrameLayout(this);
        int side = Math.round(20 * getResources().getDisplayMetrics().density);
        frame.setPadding(side, side / 2, side, 0);
        frame.addView(field);
        new AlertDialog.Builder(this)
                .setTitle(R.string.add_place)
                .setView(frame)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.search, (dialog, which) -> search(field.getText().toString().trim()))
                .show();
        field.requestFocus();
    }

    private void search(String name) {
        if (name.length() < 2) return;
        toast(R.string.searching);
        background(() -> {
            try {
                List<Net.Found> found = Net.search(name);
                onScreen(() -> offer(found));
            } catch (IOException | JSONException | RuntimeException e) {
                onScreen(() -> toast(R.string.no_network));
            }
        });
    }

    private void offer(List<Net.Found> found) {
        if (found.isEmpty()) {
            toast(R.string.nothing_found);
            return;
        }
        String[] labels = new String[found.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = found.get(i).label;
        new AlertDialog.Builder(this).setItems(labels, (dialog, which) -> add(found.get(which).place)).show();
    }

    private void add(Place place) {
        store.put(place);
        store.setShown(place.id);
        changed();
        if (store.firstOffer() && !SkyWidget.exists(this)) pinWidget();
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void usePosition() {
        if (allowed()) findPosition(true);
        else requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_LOCATION || results.length == 0) return;
        if (allowed()) findPosition(true);
        else askPlace();
    }

    /** asked : la personne attend une réponse. Sinon, la position est seulement rafraîchie. */
    private void findPosition(boolean asked) {
        LocationManager manager = getSystemService(LocationManager.class);
        String provider = null;
        for (String candidate : new String[]{LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            if (provider == null && manager.hasProvider(candidate) && manager.isProviderEnabled(candidate)) provider = candidate;
        }
        if (provider == null) {
            if (asked) noPosition();
            return;
        }
        if (asked) toast(R.string.searching);
        try {
            manager.getCurrentLocation(provider, null, getMainExecutor(), location -> {
                if (isDestroyed()) return;
                if (location == null) {
                    if (asked) noPosition();
                } else {
                    background(() -> {
                        Place place = new Place(Place.HERE, nameOf(location), location.getLatitude(), location.getLongitude());
                        onScreen(() -> {
                            if (asked) {
                                add(place);
                            } else {
                                for (Place known : store.places()) if (known.id.equals(Place.HERE)) store.put(place);
                                changed();
                            }
                        });
                    });
                }
            });
        } catch (SecurityException e) {
            if (asked) noPosition();
        }
    }

    private void noPosition() {
        toast(R.string.no_position);
        if (store.places().isEmpty()) askPlace();
    }

    private String nameOf(Location location) {
        try {
            List<Address> addresses = Geocoder.isPresent()
                    ? new Geocoder(this, Locale.getDefault()).getFromLocation(location.getLatitude(), location.getLongitude(), 1) : null;
            if (addresses != null && !addresses.isEmpty() && addresses.get(0).getLocality() != null) return addresses.get(0).getLocality();
        } catch (IOException | RuntimeException e) {
            // pas de nom : la position suffit pour la météo
        }
        return getString(R.string.my_position);
    }

    /** Android demande toujours de confirmer : aucune application ne peut poser un widget seule. */
    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported() || !manager.requestPinAppWidget(SkyWidget.component(this), null, null)) {
            toast(R.string.add_by_hand);
        }
    }
}

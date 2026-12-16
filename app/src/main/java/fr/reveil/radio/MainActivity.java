package fr.reveil.radio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.IntConsumer;

/** L'unique écran : l'heure, les jours, la station et les vérifications. */
public class MainActivity extends Activity {
    private Settings settings;
    private AudioManager audio;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        settings = new Settings(this);
        audio = getSystemService(AudioManager.class);

        findViewById(R.id.listen).setOnClickListener(v -> startForegroundService(RadioService.intent(this, RadioService.ACTION_TOGGLE)));
        Switch enabled = findViewById(R.id.enabled);
        enabled.setChecked(settings.enabled());
        enabled.setOnCheckedChangeListener((v, on) -> {
            settings.setEnabled(on);
            changed();
        });
        findViewById(R.id.time).setOnClickListener(v -> new TimePickerDialog(this, (picker, hour, minute) -> {
            settings.setTime(hour, minute);
            changed();
        }, settings.hour(), settings.minute(), DateFormat.is24HourFormat(this)).show());
        addDays();

        String[] stations = new String[Station.values().length];
        for (Station station : Station.values()) stations[station.ordinal()] = station.title;
        spinner(R.id.stations, stations, settings.station().ordinal(), i -> settings.setStation(Station.values()[i]));
        int chosen = 1;
        for (int i = 0; i < Settings.DURATIONS.length; i++) if (Settings.DURATIONS[i] == settings.minutes()) chosen = i;
        spinner(R.id.durations, getResources().getStringArray(R.array.duration_names), chosen, i -> settings.setMinutes(Settings.DURATIONS[i]));
        setUpVolume();

        findViewById(R.id.test).setOnClickListener(v -> {
            Alarms.ringOnceIn(this, 60_000);
            changed();
            toast(R.string.test_set);
        });
        findViewById(R.id.pin).setOnClickListener(v -> pinWidget());
        findViewById(R.id.exact).setOnClickListener(v -> open(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri())));
        findViewById(R.id.battery).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.battery)
                .setMessage(R.string.battery_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.open_settings, (dialog, which) -> open(
                        new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())))
                .show());

        if (state == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        RadioService.listener = this::show;
        SeekBar volume = findViewById(R.id.volume);
        volume.setProgress(audio.getStreamVolume(AudioManager.STREAM_ALARM));
        changed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        RadioService.listener = null;
    }

    private void changed() {
        Alarms.schedule(this);
        show();
        RadioWidget.refreshAll(this);
    }

    private void show() {
        String now = RadioService.stateText(this);
        String next = Alarms.nextText(this);
        TextView status = findViewById(R.id.status);
        status.setText(now != null ? now : next != null ? getString(R.string.next, next)
                : getString(settings.enabled() ? R.string.no_day : R.string.off));
        Button listen = findViewById(R.id.listen);
        listen.setText(RadioService.active() ? R.string.stop : R.string.listen);
        Button time = findViewById(R.id.time);
        time.setText(LocalTime.of(settings.hour(), settings.minute()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)));
        findViewById(R.id.exact).setVisibility(Alarms.exactAllowed(this) ? View.GONE : View.VISIBLE);
        showVolumeWarning();
    }

    private void addDays() {
        ViewGroup row = findViewById(R.id.days);
        String[] letters = getResources().getStringArray(R.array.day_letters);
        for (DayOfWeek day : DayOfWeek.values()) {
            int bit = 1 << (day.getValue() - 1);
            ToggleButton button = new ToggleButton(this);
            button.setTextOn(letters[day.getValue() - 1]);
            button.setTextOff(letters[day.getValue() - 1]);
            button.setChecked(Schedule.has(settings.days(), day));
            button.setContentDescription(day.getDisplayName(TextStyle.FULL, Locale.getDefault()));
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setPadding(0, 0, 0, 0);
            button.setOnCheckedChangeListener((v, on) -> {
                settings.setDays(on ? settings.days() | bit : settings.days() & ~bit);
                changed();
            });
            row.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
    }

    private void spinner(int id, String[] names, int selected, IntConsumer chosen) {
        Spinner spinner = findViewById(id);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected, false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long row) {
                chosen.accept(position);
                changed();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setUpVolume() {
        SeekBar volume = findViewById(R.id.volume);
        volume.setMin(audio.getStreamMinVolume(AudioManager.STREAM_ALARM));
        volume.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM));
        volume.setContentDescription(getString(R.string.alarm_volume));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                try {
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, progress, 0);
                } catch (SecurityException e) {
                    toast(R.string.not_available);
                }
                showVolumeWarning();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
    }

    private void showVolumeWarning() {
        boolean low = audio.getStreamVolume(AudioManager.STREAM_ALARM) * 4 < audio.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        findViewById(R.id.volume_low).setVisibility(low ? View.VISIBLE : View.GONE);
    }

    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported() || !manager.requestPinAppWidget(RadioWidget.component(this), null, null)) {
            toast(R.string.add_by_hand);
        }
    }

    private Uri packageUri() {
        return Uri.fromParts("package", getPackageName(), null);
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast(R.string.not_available);
        }
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}

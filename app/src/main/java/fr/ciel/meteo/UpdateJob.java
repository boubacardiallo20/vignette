package fr.ciel.meteo;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.util.Log;

import org.json.JSONException;

import java.io.IOException;

/** Met à jour les prévisions dès qu'il y a du réseau. */
public class UpdateJob extends JobService {
    private static final int JOB = 1;
    private static final long MAX_AGE = 25 * 60_000;

    static void enqueueIfStale(Context context) {
        Store store = new Store(context);
        boolean stale = false;
        for (Place place : store.places()) stale |= stale(store, place);
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (!stale || scheduler.getPendingJob(JOB) != null) return;
        scheduler.schedule(new JobInfo.Builder(JOB, new ComponentName(context, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build());
    }

    private static boolean stale(Store store, Place place) {
        return Math.abs(System.currentTimeMillis() - store.fetchedAt(place.id)) > MAX_AGE;
    }

    /** Télécharge ce qui a vieilli. Faux si une ville n'a pas pu être mise à jour. Jamais sur le fil principal. */
    static synchronized boolean update(Context context) {
        Store store = new Store(context);
        boolean complete = true;
        for (Place place : store.places()) {
            if (!stale(store, place)) continue;
            try {
                String json = Net.forecast(place);
                long now = System.currentTimeMillis();
                new Forecast(json, now); // une réponse illisible ne remplace pas les bonnes prévisions
                store.setForecast(place, json, now);
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w("Ciel", "Prévisions non reçues", e);
                complete = false;
            }
        }
        return complete;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            boolean complete = update(this);
            SkyWidget.renderAll(this);
            jobFinished(params, !complete);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}

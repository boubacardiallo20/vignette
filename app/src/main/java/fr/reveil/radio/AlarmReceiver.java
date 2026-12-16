package fr.reveil.radio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** L'heure est venue, ou le téléphone a redémarré ou changé d'heure. */
public class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_RING = "fr.reveil.radio.RING";

    @Override
    public void onReceive(Context context, Intent intent) {
        Alarms.schedule(context);
        if (ACTION_RING.equals(intent.getAction())) {
            context.startForegroundService(RadioService.intent(context, RadioService.ACTION_ALARM));
        }
        RadioWidget.refreshAll(context);
    }
}

package fr.pastille.contacts;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/** Sans écran : ouvre la discussion du widget touché. */
public class OpenActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String key = getIntent().getStringExtra(BadgeWidget.EXTRA_CHAT);
        Chat chat = key == null ? null : Store.chat(this, key);
        if (chat != null) {
            PendingIntent opener = Listener.opener(chat.key);
            boolean notified = opener != null;
            boolean chatOpened = (notified && send(opener)) || openNumber(chat);
            if (!chatOpened) openApp(chat);
            // Sans notification, WhatsApp ne dira pas que c'est lu : ouvrir vaut lecture.
            if (chatOpened || !notified) {
                chat.readAll();
                Store.save(this, chat);
                BadgeWidget.refreshAll(this);
            }
        }
        finish();
    }

    private boolean send(PendingIntent opener) {
        ActivityOptions options = ActivityOptions.makeBasic();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        }
        try {
            opener.send(this, 0, null, null, null, null, options.toBundle());
            return true;
        } catch (PendingIntent.CanceledException e) {
            return false;
        }
    }

    private boolean openNumber(Chat chat) {
        if (chat.number.isEmpty()) return false;
        return start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + chat.number)).setPackage(chat.app));
    }

    private void openApp(Chat chat) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(chat.app);
        if (launch == null || !start(launch)) Toast.makeText(this, R.string.no_whatsapp, Toast.LENGTH_LONG).show();
    }

    private boolean start(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}

package fr.pastille.contacts;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.List;

/** L'autorisation, la liste des discussions, et le choix du contact d'un widget. */
public class MainActivity extends Activity {
    private static final int REQUEST_CONTACT = 1;
    private static final int REQUEST_PHOTO = 2;
    private static final String STATE_PHOTO_CHAT = "photoChat";

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private String photoChat;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        if (state != null) photoChat = state.getString(STATE_PHOTO_CHAT);

        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
            if (info != null && BadgeWidget.component(this).equals(info.provider)) widgetId = id;
            setResult(RESULT_CANCELED);
        }

        findViewById(R.id.access).setOnClickListener(v -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, Listener.class).flattenToString())));
        findViewById(R.id.blocked).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.blocked)
                .setMessage(R.string.blocked_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.app_info, (dialog, which) -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))
                .show());
        findViewById(R.id.add_contact).setOnClickListener(v -> pick(new Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), REQUEST_CONTACT));
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
        BadgeWidget.refreshAll(this);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(STATE_PHOTO_CHAT, photoChat);
    }

    private boolean choosing() {
        return widgetId != AppWidgetManager.INVALID_APPWIDGET_ID;
    }

    private void show() {
        boolean access = BadgeWidget.hasAccess(this);
        TextView status = findViewById(R.id.status);
        status.setText(!access ? R.string.status_off : choosing() ? R.string.status_choose : R.string.status_on);
        findViewById(R.id.access).setVisibility(access ? View.GONE : View.VISIBLE);
        findViewById(R.id.blocked).setVisibility(access ? View.GONE : View.VISIBLE);

        List<Chat> chats = Store.chats(this);
        TextView title = findViewById(R.id.list_title);
        title.setText(chats.isEmpty() ? R.string.no_chat : R.string.chats);
        ViewGroup list = findViewById(R.id.chats);
        list.removeAllViews();
        for (Chat chat : chats) {
            View row = getLayoutInflater().inflate(R.layout.chat_row, list, false);
            int count = chat.count();
            ImageView avatar = row.findViewById(R.id.row_avatar);
            avatar.setImageBitmap(Avatar.draw(Store.photo(this, chat.key), chat.name,
                    !access || count == 0 ? null : count > 99 ? "99+" : String.valueOf(count), false));
            TextView name = row.findViewById(R.id.row_name);
            name.setText(chat.name);
            row.setContentDescription(BadgeWidget.describe(this, chat));
            row.setOnClickListener(v -> {
                if (choosing()) choose(chat.key);
                else showMenu(chat);
            });
            list.addView(row);
        }
    }

    private void choose(String key) {
        Store.setWidget(this, widgetId, key);
        BadgeWidget.refreshAll(this);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        finish();
    }

    private void showMenu(Chat chat) {
        String[] items = {getString(R.string.add_widget), getString(R.string.choose_photo), getString(R.string.reset), getString(R.string.forget)};
        new AlertDialog.Builder(this).setTitle(chat.name).setItems(items, (dialog, which) -> {
            if (which == 0) {
                pin(chat);
                return;
            }
            if (which == 1) {
                photoChat = chat.key;
                pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), REQUEST_PHOTO);
                return;
            }
            if (which == 2) {
                Chat now = Store.chat(this, chat.key);
                if (now != null) {
                    now.readAll();
                    Store.save(this, now);
                }
            } else {
                Store.forget(this, chat.key);
            }
            show();
            BadgeWidget.refreshAll(this);
        }).show();
    }

    private void pin(Chat chat) {
        // Modifiable : c'est le système qui y ajoute le numéro du nouveau widget.
        Intent pinned = new Intent(this, BadgeWidget.class).setAction(BadgeWidget.ACTION_PINNED)
                .setData(Uri.parse("pastille://pin/" + chat.key)).putExtra(BadgeWidget.EXTRA_CHAT, chat.key);
        PendingIntent callback = PendingIntent.getBroadcast(this, 0, pinned, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported() || !manager.requestPinAppWidget(BadgeWidget.component(this), null, callback)) {
            Toast.makeText(this, R.string.add_by_hand, Toast.LENGTH_LONG).show();
        }
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }

    private void pick(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == REQUEST_CONTACT) addContact(data.getData());
        else if (request == REQUEST_PHOTO && photoChat != null) setPhoto(photoChat, data.getData());
    }

    private void addContact(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return;
            String name = cursor.getString(0);
            String typed = cursor.getString(1) == null ? "" : cursor.getString(1).trim();
            String digits = typed.replaceAll("\\D", "");
            boolean international = typed.startsWith("+") || typed.startsWith("00");
            for (Chat known : Store.chats(this)) {
                if (Listener.sameNumber(known.number, digits) || (name != null && known.name.equalsIgnoreCase(name))) {
                    if (choosing()) choose(known.key);
                    else showMenu(known);
                    return;
                }
            }
            Chat chat = Store.create();
            chat.name = name == null ? typed : name;
            // Sans indicatif du pays, le numéro ne permet pas d'ouvrir WhatsApp : on attend le premier message.
            chat.number = international ? digits.replaceFirst("^00", "") : "";
            Store.save(this, chat);
            if (choosing()) choose(chat.key);
        } catch (SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }

    private void setPhoto(String key, Uri uri) {
        Chat chat = Store.chat(this, key);
        if (chat == null) return;
        try {
            Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                int shortSide = Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                decoder.setTargetSampleSize(Math.max(1, shortSide / 256));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            Store.setPhoto(this, key, Avatar.square(new BitmapDrawable(getResources(), bitmap)));
            chat.ownPhoto = true;
            Store.save(this, chat);
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, R.string.photo_unreadable, Toast.LENGTH_LONG).show();
        }
    }
}

package fr.vignette.photos;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Lit les photos du seul dossier que la personne a choisi. */
final class PhotoStore {
    private static final String PREFS = "vignette";
    private static final String KEY_FOLDER = "folder";
    private static final int MAX_DEPTH = 3;
    private static final int MAX_PHOTOS = 10000;

    static final class Photo {
        final Uri uri;
        final long modified;

        Photo(Uri uri, long modified) {
            this.uri = uri;
            this.modified = modified;
        }
    }

    private PhotoStore() {
    }

    static Uri folder(Context context) {
        String saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FOLDER, null);
        return saved == null ? null : Uri.parse(saved);
    }

    static void setFolder(Context context, Uri tree) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_FOLDER, tree.toString()).apply();
    }

    /** Toutes les photos, mélangées. Une photo prise un même jour d'une autre année passe en premier. */
    static List<Photo> shuffled(Context context) {
        List<Photo> photos = new ArrayList<>();
        Uri tree = folder(context);
        if (tree == null) return photos;
        collect(context.getContentResolver(), tree, DocumentsContract.getTreeDocumentId(tree), 0, photos);
        Collections.shuffle(photos);
        LocalDate today = LocalDate.now();
        for (int i = 0; i < photos.size(); i++) {
            if (yearsAgo(day(photos.get(i).modified), today) > 0) {
                Collections.swap(photos, 0, i);
                break;
            }
        }
        return photos;
    }

    private static void collect(ContentResolver resolver, Uri tree, String parentId, int depth, List<Photo> out) {
        List<String> folders = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_DISPLAY_NAME};
        try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
            while (cursor != null && cursor.moveToNext() && out.size() < MAX_PHOTOS) {
                String id = cursor.getString(0);
                String type = cursor.getString(1);
                String name = cursor.getString(3);
                if (type == null || (name != null && name.startsWith("."))) continue;
                if (Document.MIME_TYPE_DIR.equals(type)) {
                    folders.add(id);
                } else if (type.startsWith("image/")) {
                    out.add(new Photo(DocumentsContract.buildDocumentUriUsingTree(tree, id), cursor.getLong(2)));
                }
            }
        } catch (RuntimeException e) {
            return; // dossier supprimé ou accès retiré
        }
        if (depth < MAX_DEPTH) {
            for (String id : folders) collect(resolver, tree, id, depth + 1, out);
        }
    }

    /** La photo, droite, réduite à maxPixels au plus. */
    static Bitmap load(Context context, Uri uri, double maxPixels) throws IOException {
        ImageDecoder.Source source = ImageDecoder.createSource(context.getContentResolver(), uri);
        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            double scale = Math.min(1, Math.sqrt(maxPixels / ((double) width * height)));
            decoder.setTargetSize(Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    /** « Il y a 3 ans » pour un anniversaire, sinon la date. Vide si la date est inconnue. */
    static String caption(Context context, Photo photo) {
        LocalDate taken = taken(context, photo);
        if (taken == null) return "";
        int years = yearsAgo(taken, LocalDate.now());
        if (years > 0) return context.getResources().getQuantityString(R.plurals.years_ago, years, years);
        return taken.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
    }

    private static LocalDate taken(Context context, Photo photo) {
        try (InputStream in = context.getContentResolver().openInputStream(photo.uri)) {
            if (in != null) {
                String date = new ExifInterface(in).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
                if (date != null) return LocalDateTime.parse(date.trim(), DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")).toLocalDate();
            }
        } catch (IOException | DateTimeParseException | SecurityException e) {
            // pas de date dans le fichier : on prend celle du fichier lui-même
        }
        return day(photo.modified);
    }

    private static LocalDate day(long millis) {
        return millis <= 0 ? null : Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static int yearsAgo(LocalDate then, LocalDate today) {
        if (then == null || then.getMonthValue() != today.getMonthValue() || then.getDayOfMonth() != today.getDayOfMonth()) return 0;
        return Math.max(0, today.getYear() - then.getYear());
    }
}

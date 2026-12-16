package fr.vignette.photos;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Lit les photos des seuls dossiers que la personne a choisis, et retient lesquelles afficher. */
final class PhotoStore {
    private static final String PREFS = "vignette";
    private static final String KEY_FOLDERS = "folders";
    private static final String KEY_ONLY = "only";
    private static final String KEY_MARKS = "marks";
    private static final int MAX_DEPTH = 3;
    private static final int MAX_PHOTOS = 10000;

    static final class Photo {
        final Uri uri;
        final long modified;

        Photo(Uri uri, long modified) {
            this.uri = uri;
            this.modified = modified;
        }

        /** Le même nom pour une photo, quel que soit le dossier choisi qui y mène. */
        String key() {
            return PhotoStore.key(uri);
        }
    }

    private PhotoStore() {
    }

    /**
     * Le choix des photos. Tout coché au départ : marks contient les photos décochées, et une nouvelle photo
     * s'affiche. Après « Tout décocher » (only) : marks contient les seules photos à afficher.
     */
    static final class Choice {
        private final boolean only;
        private final Set<String> marks;

        private Choice(boolean only, Set<String> marks) {
            this.only = only;
            this.marks = marks;
        }

        boolean shows(Photo photo) {
            return only == marks.contains(photo.key());
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String key(Uri photo) {
        return photo.getAuthority() + "/" + DocumentsContract.getDocumentId(photo);
    }

    static List<Uri> folders(Context context) {
        List<String> saved = new ArrayList<>(prefs(context).getStringSet(KEY_FOLDERS, Collections.emptySet()));
        Collections.sort(saved);
        List<Uri> folders = new ArrayList<>();
        for (String folder : saved) folders.add(Uri.parse(folder));
        return folders;
    }

    static void addFolder(Context context, Uri tree) {
        Set<String> folders = new HashSet<>(prefs(context).getStringSet(KEY_FOLDERS, Collections.emptySet()));
        folders.add(tree.toString());
        prefs(context).edit().putStringSet(KEY_FOLDERS, folders).apply();
    }

    /** Oublie le dossier. Sans plus aucun dossier, le choix des photos repart de zéro. */
    static void removeFolder(Context context, Uri tree) {
        Set<String> folders = new HashSet<>(prefs(context).getStringSet(KEY_FOLDERS, Collections.emptySet()));
        folders.remove(tree.toString());
        prefs(context).edit().putStringSet(KEY_FOLDERS, folders).apply();
        if (folders.isEmpty()) showAll(context, true);
    }

    static Choice choice(Context context) {
        SharedPreferences prefs = prefs(context);
        return new Choice(prefs.getBoolean(KEY_ONLY, false), new HashSet<>(prefs.getStringSet(KEY_MARKS, Collections.emptySet())));
    }

    static void show(Context context, String key, boolean shown) {
        Choice choice = choice(context);
        if (shown == choice.only) choice.marks.add(key);
        else choice.marks.remove(key);
        prefs(context).edit().putStringSet(KEY_MARKS, choice.marks).apply();
    }

    static void showAll(Context context, boolean shown) {
        prefs(context).edit().putBoolean(KEY_ONLY, !shown).remove(KEY_MARKS).apply();
    }

    /** Toutes les photos des dossiers, une seule fois chacune, les plus récentes d'abord. */
    static List<Photo> all(Context context) {
        List<Photo> found = new ArrayList<>();
        for (Uri tree : folders(context)) {
            collect(context.getContentResolver(), tree, DocumentsContract.getTreeDocumentId(tree), 0, found);
        }
        Set<String> seen = new HashSet<>();
        found.removeIf(photo -> !seen.add(photo.key()));
        found.sort((a, b) -> Long.compare(b.modified, a.modified));
        return found;
    }

    /** Les photos à afficher, mélangées. Une photo prise un même jour d'une autre année passe en premier. */
    static List<Photo> shuffled(Context context) {
        List<Photo> photos = all(context);
        Choice choice = choice(context);
        photos.removeIf(photo -> !choice.shows(photo));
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
        return format(taken);
    }

    /** La date du fichier, rapide à lire. */
    static String fileDate(Photo photo) {
        LocalDate day = day(photo.modified);
        return day == null ? "" : format(day);
    }

    private static String format(LocalDate date) {
        return date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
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

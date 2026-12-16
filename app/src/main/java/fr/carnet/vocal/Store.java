package fr.carnet.vocal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Les livres et les notes : un fichier carnet.json, et un fichier audio par note. */
final class Store {
    static final String DEFAULT_BOOK = "vrac";
    private static final String INDEX = "carnet.json";
    private static final Object LOCK = new Object();

    static final class Book {
        final String id;
        String title;

        Book(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    static final class Note {
        final String id;
        String book;
        final long time;
        final long duration;
        String text;

        Note(String id, String book, long time, long duration, String text) {
            this.id = id;
            this.book = book;
            this.time = time;
            this.duration = duration;
            this.text = text;
        }
    }

    private static final class Data {
        final List<Book> books = new ArrayList<>();
        final List<Note> notes = new ArrayList<>();
    }

    private interface Change {
        void apply(Data data);
    }

    private final File dir;
    private final String defaultTitle;

    Store(File dir, String defaultTitle) {
        this.dir = dir;
        this.defaultTitle = defaultTitle;
    }

    // Lecture

    List<Book> books() {
        return load().books;
    }

    /** Le livre, ou « Idées en vrac » s'il n'existe plus. */
    Book book(String id) {
        List<Book> books = books();
        for (Book book : books) if (book.id.equals(id)) return book;
        return books.get(0);
    }

    /** Les notes d'un livre, ou toutes si book est null, la plus récente d'abord. */
    List<Note> notes(String book) {
        List<Note> notes = load().notes;
        if (book != null) notes.removeIf(note -> !note.book.equals(book));
        notes.sort((a, b) -> Long.compare(b.time, a.time));
        return notes;
    }

    Map<String, Integer> counts() {
        Map<String, Integer> counts = new HashMap<>();
        for (Note note : load().notes) counts.merge(note.book, 1, Integer::sum);
        return counts;
    }

    File audio(String noteId) {
        File folder = new File(dir, "audio");
        folder.mkdirs();
        return new File(folder, noteId + ".m4a");
    }

    // Changements

    void addBook(String title) {
        change(data -> data.books.add(new Book(UUID.randomUUID().toString(), title)));
    }

    void renameBook(String id, String title) {
        change(data -> {
            for (Book book : data.books) if (book.id.equals(id)) book.title = title;
        });
    }

    /** Ses notes passent dans « Idées en vrac ». */
    void removeBook(String id) {
        if (id.equals(DEFAULT_BOOK)) return;
        change(data -> {
            data.books.removeIf(book -> book.id.equals(id));
            for (Note note : data.notes) if (note.book.equals(id)) note.book = DEFAULT_BOOK;
        });
    }

    /** Le fichier audio doit déjà être en place. */
    void addNote(Note note) {
        change(data -> data.notes.add(note));
    }

    void setText(String noteId, String text) {
        change(data -> {
            for (Note note : data.notes) if (note.id.equals(noteId)) note.text = text;
        });
    }

    void move(String noteId, String book) {
        change(data -> {
            for (Note note : data.notes) if (note.id.equals(noteId)) note.book = book;
        });
    }

    void delete(String noteId) {
        change(data -> data.notes.removeIf(note -> note.id.equals(noteId)));
        audio(noteId).delete();
    }

    // Sauvegarde

    /** Écrit tout dans un ZIP : carnet.json d'abord, puis les enregistrements classés par livre. Rend le nombre de notes. */
    int export(OutputStream out) throws IOException, JSONException {
        Data data = load();
        Map<String, String> titles = new HashMap<>();
        for (Book book : data.books) titles.put(book.id, book.title);
        Map<String, String> paths = new HashMap<>();
        data.notes.removeIf(note -> !audio(note.id).isFile());
        for (Note note : data.notes) paths.put(note.id, path(note, titles.get(note.book)));
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(INDEX));
            zip.write(toJson(data, paths).toString(2).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Note note : data.notes) {
                zip.putNextEntry(new ZipEntry(paths.get(note.id)));
                Files.copy(audio(note.id).toPath(), zip);
                zip.closeEntry();
            }
        }
        return data.notes.size();
    }

    private static String path(Note note, String title) {
        String folder = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("^[. ]+|[. ]+$", "");
        if (folder.isEmpty()) folder = "Livre";
        LocalDateTime date = LocalDateTime.ofInstant(Instant.ofEpochMilli(note.time), ZoneId.systemDefault());
        return folder + "/" + DateTimeFormatter.ofPattern("yyyy-MM-dd HH'h'mm").format(date) + " " + note.id.substring(0, 8) + ".m4a";
    }

    /** Ajoute les livres et les notes d'une sauvegarde. Ce qui existe déjà ne change pas. Rend le nombre de notes ajoutées. */
    int restore(InputStream in) throws IOException, JSONException {
        Data current = load();
        Map<String, Note> wanted = new HashMap<>();
        List<Note> added = new ArrayList<>();
        Data saved;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry first = zip.getNextEntry();
            if (first == null || !INDEX.equals(first.getName())) throw new IOException("pas une sauvegarde");
            JSONObject json = new JSONObject(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            saved = fromJson(json);
            JSONArray notes = json.getJSONArray("notes");
            for (int i = 0; i < saved.notes.size(); i++) {
                Note note = saved.notes.get(i);
                checkId(note.id);
                boolean known = false;
                for (Note mine : current.notes) if (mine.id.equals(note.id)) known = true;
                if (!known) wanted.put(notes.getJSONObject(i).getString("file"), note);
            }
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                Note note = wanted.remove(entry.getName());
                if (note == null) continue;
                Files.copy(zip, audio(note.id).toPath(), StandardCopyOption.REPLACE_EXISTING);
                added.add(note);
            }
        }
        change(data -> {
            Map<String, String> books = new HashMap<>(); // livre de la sauvegarde vers livre du carnet
            for (Book book : saved.books) {
                Book same = null;
                for (Book mine : data.books) if (mine.id.equals(book.id)) same = mine;
                if (same == null) for (Book mine : data.books) if (mine.title.equalsIgnoreCase(book.title)) same = mine;
                if (same == null) {
                    same = book;
                    data.books.add(book);
                }
                books.put(book.id, same.id);
            }
            for (Note note : added) {
                note.book = books.getOrDefault(note.book, DEFAULT_BOOK);
                data.notes.add(note);
            }
        });
        return added.size();
    }

    /** Un identifiant sert de nom de fichier : rien d'autre qu'un UUID n'est accepté. */
    private static void checkId(String id) throws IOException {
        if (!id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) throw new IOException("identifiant invalide");
    }

    // Fichier

    private void change(Change change) {
        synchronized (LOCK) {
            Data data = load();
            change.apply(data);
            try {
                Path target = new File(dir, INDEX).toPath();
                Path next = new File(dir, INDEX + ".tmp").toPath();
                Files.write(next, toJson(data, null).toString().getBytes(StandardCharsets.UTF_8));
                Files.move(next, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | JSONException e) {
                throw new IllegalStateException("carnet non enregistré", e);
            }
        }
    }

    private Data load() {
        synchronized (LOCK) {
            File file = new File(dir, INDEX);
            Data data;
            if (file.isFile()) {
                try {
                    data = fromJson(new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)));
                } catch (IOException | JSONException e) {
                    // Ne jamais repartir d'un carnet vide : il remplacerait les notes.
                    throw new IllegalStateException("carnet illisible", e);
                }
            } else {
                data = new Data();
            }
            boolean hasDefault = false;
            for (Book book : data.books) if (book.id.equals(DEFAULT_BOOK)) hasDefault = true;
            if (!hasDefault) data.books.add(0, new Book(DEFAULT_BOOK, defaultTitle));
            return data;
        }
    }

    private static JSONObject toJson(Data data, Map<String, String> paths) throws JSONException {
        JSONArray books = new JSONArray();
        for (Book book : data.books) books.put(new JSONObject().put("id", book.id).put("title", book.title));
        JSONArray notes = new JSONArray();
        for (Note note : data.notes) {
            JSONObject json = new JSONObject().put("id", note.id).put("book", note.book).put("time", note.time)
                    .put("duration", note.duration).put("text", note.text);
            if (paths != null) json.put("file", paths.get(note.id));
            notes.put(json);
        }
        return new JSONObject().put("version", 1).put("books", books).put("notes", notes);
    }

    private static Data fromJson(JSONObject json) throws JSONException {
        Data data = new Data();
        JSONArray books = json.getJSONArray("books");
        for (int i = 0; i < books.length(); i++) {
            JSONObject book = books.getJSONObject(i);
            data.books.add(new Book(book.getString("id"), book.getString("title")));
        }
        JSONArray notes = json.getJSONArray("notes");
        for (int i = 0; i < notes.length(); i++) {
            JSONObject note = notes.getJSONObject(i);
            data.notes.add(new Note(note.getString("id"), note.getString("book"), note.getLong("time"),
                    note.getLong("duration"), note.getString("text")));
        }
        return data;
    }
}

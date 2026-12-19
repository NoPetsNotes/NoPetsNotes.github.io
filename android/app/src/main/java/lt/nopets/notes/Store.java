package lt.nopets.notes;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Notes kept on the phone, so the app and widget work offline. */
public class Store {
    private static final Object LOCK = new Object();

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("notes", Context.MODE_PRIVATE);
    }

    public static List<Note> notes(Context c) {
        synchronized (LOCK) {
            List<Note> list = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(prefs(c).getString("cache", "[]"));
                for (int i = 0; i < a.length(); i++) list.add(Note.fromJson(a.getJSONObject(i)));
            } catch (JSONException ignored) { }
            Collections.sort(list, (x, y) -> Long.compare(y.updated, x.updated));
            return list;
        }
    }

    private static void write(Context c, List<Note> list) {
        JSONArray a = new JSONArray();
        try {
            for (Note n : list) a.put(n.toJson());
        } catch (JSONException ignored) { }
        prefs(c).edit().putString("cache", a.toString()).apply();
    }

    public static Note get(Context c, String id) {
        for (Note n : notes(c)) if (n.id.equals(id)) return n;
        return null;
    }

    /** Save a note edited on this phone. */
    public static void put(Context c, Note note) {
        synchronized (LOCK) {
            List<Note> list = notes(c);
            boolean found = false;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(note.id)) { list.set(i, note); found = true; }
            }
            if (!found) list.add(note);
            write(c, list);
        }
    }

    public static void delete(Context c, String id) {
        synchronized (LOCK) {
            List<Note> list = notes(c);
            List<Note> keep = new ArrayList<>();
            for (Note n : list) if (!n.id.equals(id)) keep.add(n);
            write(c, keep);
            Set<String> del = deleted(c);
            del.add(id);
            prefs(c).edit().putStringSet("deleted", del).apply();
        }
    }

    public static Set<String> deleted(Context c) {
        return new HashSet<>(prefs(c).getStringSet("deleted", new HashSet<>()));
    }

    static void undelete(Context c, String id) {
        synchronized (LOCK) {
            Set<String> del = deleted(c);
            del.remove(id);
            prefs(c).edit().putStringSet("deleted", del).apply();
        }
    }

    /** After a note was sent: clear its flag, unless it was edited again meanwhile. */
    static void markClean(Context c, String id, long updated) {
        synchronized (LOCK) {
            List<Note> list = notes(c);
            for (Note n : list) if (n.id.equals(id) && n.updated == updated) n.dirty = false;
            write(c, list);
        }
    }

    /** Combine the notes from Firebase with unsent changes on this phone. */
    static void merge(Context c, List<Note> remote) {
        synchronized (LOCK) {
            Map<String, Note> local = new HashMap<>();
            for (Note n : notes(c)) local.put(n.id, n);
            Set<String> del = deleted(c);
            List<Note> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Note r : remote) {
                if (del.contains(r.id)) continue;
                seen.add(r.id);
                Note l = local.get(r.id);
                out.add(l != null && l.dirty && l.updated >= r.updated ? l : r);
            }
            for (Note l : local.values()) if (l.dirty && !seen.contains(l.id)) out.add(l);
            write(c, out);
        }
    }

    public static void clearAll(Context c) {
        synchronized (LOCK) {
            prefs(c).edit().clear().apply();
        }
    }

    public static void refreshWidgets(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, NotesWidget.class));
        if (ids.length > 0) m.notifyAppWidgetViewDataChanged(ids, R.id.list);
    }
}

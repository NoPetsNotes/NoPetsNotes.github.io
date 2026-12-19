package lt.nopets.notes;

import org.json.JSONException;
import org.json.JSONObject;

/** One note, stored the same way as in the web notepad. */
public class Note {
    public String id;
    public String title = "";
    public String body = "";
    public long created;
    public long updated;
    /** Changed on this phone and not yet sent to Firebase. */
    public boolean dirty;

    public static String newId() {
        String rnd = Long.toString((long) (Math.random() * 60466176L), 36);
        return Long.toString(System.currentTimeMillis(), 36) + rnd;
    }

    public String displayTitle() {
        String t = title.trim();
        return t.isEmpty() ? "Untitled" : t;
    }

    public String preview() {
        return body.replaceAll("\\s+", " ").trim();
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("title", title);
        o.put("body", body);
        o.put("created", created);
        o.put("updated", updated);
        o.put("dirty", dirty);
        return o;
    }

    static Note fromJson(JSONObject o) {
        Note n = new Note();
        n.id = o.optString("id");
        n.title = o.optString("title", "");
        n.body = o.optString("body", "");
        n.created = o.optLong("created");
        n.updated = o.optLong("updated");
        n.dirty = o.optBoolean("dirty");
        return n;
    }
}

package lt.nopets.notes;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Talks to Firebase (sign-in and the notes database) over plain HTTPS. */
public class Api {
    // Same Firebase project as the web notepad
    static final String API_KEY = "AIzaSyBxQEBfkbftLlt7BYgPVxaZKvgIr3ovx7E";
    static final String PROJECT = "nopetsnotes";
    static final String DB = "https://firestore.googleapis.com/v1/projects/" + PROJECT + "/databases/(default)/documents";

    public static class ApiException extends IOException {
        public final int code;
        ApiException(int code, String msg) { super(msg); this.code = code; }
    }

    private static final Object SYNC = new Object();

    static SharedPreferences auth(Context c) {
        return c.getApplicationContext().getSharedPreferences("auth", Context.MODE_PRIVATE);
    }

    public static boolean signedIn(Context c) {
        return auth(c).getString("refresh", null) != null;
    }

    public static String email(Context c) {
        return auth(c).getString("email", "");
    }

    static String http(String method, String url, String body, String type, String bearer) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15000);
        con.setReadTimeout(20000);
        if (method.equals("PATCH")) {
            try {
                con.setRequestMethod("PATCH"); // supported on Android
            } catch (java.net.ProtocolException e) {
                // Fallback: Google APIs accept this override
                con.setRequestMethod("POST");
                con.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            }
        } else {
            con.setRequestMethod(method);
        }
        if (bearer != null) con.setRequestProperty("Authorization", "Bearer " + bearer);
        if (body != null) {
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", type);
            try (OutputStream os = con.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = con.getResponseCode();
        InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
        String text = "";
        if (in != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            in.close();
            text = bo.toString("UTF-8");
        }
        con.disconnect();
        if (code >= 400) {
            String msg = "HTTP " + code;
            try {
                msg = new JSONObject(text).getJSONObject("error").optString("message", msg);
            } catch (Exception ignored) { }
            throw new ApiException(code, msg);
        }
        return text;
    }

    /** Sign in with email + the phone app password. */
    public static void signIn(Context c, String email, String password) throws Exception {
        JSONObject req = new JSONObject();
        req.put("email", email);
        req.put("password", password);
        req.put("returnSecureToken", true);
        String res = http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + API_KEY,
                req.toString(), "application/json", null);
        JSONObject o = new JSONObject(res);
        auth(c).edit()
                .putString("email", o.optString("email", email))
                .putString("uid", o.getString("localId"))
                .putString("refresh", o.getString("refreshToken"))
                .putString("token", o.getString("idToken"))
                .putLong("exp", System.currentTimeMillis() + o.optLong("expiresIn", 3600) * 1000 - 120000)
                .apply();
    }

    public static void signOut(Context c) {
        auth(c).edit().clear().apply();
        Store.clearAll(c);
    }

    static String token(Context c) throws Exception {
        SharedPreferences p = auth(c);
        String t = p.getString("token", null);
        if (t != null && System.currentTimeMillis() < p.getLong("exp", 0)) return t;
        String refresh = p.getString("refresh", null);
        if (refresh == null) throw new ApiException(401, "Not signed in");
        String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8");
        String res = http("POST", "https://securetoken.googleapis.com/v1/token?key=" + API_KEY,
                body, "application/x-www-form-urlencoded", null);
        JSONObject o = new JSONObject(res);
        t = o.getString("id_token");
        p.edit()
                .putString("token", t)
                .putString("refresh", o.getString("refresh_token"))
                .putString("uid", o.getString("user_id"))
                .putLong("exp", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000 - 120000)
                .apply();
        return t;
    }

    static String notesUrl(Context c) {
        return DB + "/users/" + auth(c).getString("uid", "") + "/notes";
    }

    static long num(JSONObject fields, String key) {
        JSONObject v = fields.optJSONObject(key);
        if (v == null) return 0;
        if (v.has("integerValue")) return Long.parseLong(v.optString("integerValue", "0"));
        if (v.has("doubleValue")) return (long) v.optDouble("doubleValue", 0);
        return 0;
    }

    static String str(JSONObject fields, String key) {
        JSONObject v = fields.optJSONObject(key);
        return v == null ? "" : v.optString("stringValue", "");
    }

    static JSONObject fields(Note n) throws Exception {
        JSONObject f = new JSONObject();
        f.put("title", new JSONObject().put("stringValue", n.title));
        f.put("body", new JSONObject().put("stringValue", n.body));
        f.put("created", new JSONObject().put("integerValue", String.valueOf(n.created)));
        f.put("updated", new JSONObject().put("integerValue", String.valueOf(n.updated)));
        return new JSONObject().put("fields", f);
    }

    /** Send changes made on this phone, then fetch every note. */
    public static void sync(Context c) throws Exception {
        synchronized (SYNC) {
            if (!signedIn(c)) return;
            String tok = token(c);
            String base = notesUrl(c);

            for (String id : Store.deleted(c)) {
                try {
                    http("DELETE", base + "/" + id, null, null, tok);
                } catch (ApiException e) {
                    if (e.code != 404) throw e;
                }
                Store.undelete(c, id);
            }

            for (Note n : Store.notes(c)) {
                if (!n.dirty) continue;
                http("PATCH", base + "/" + n.id, fields(n).toString(), "application/json", tok);
                Store.markClean(c, n.id, n.updated);
            }

            List<Note> remote = new ArrayList<>();
            String page = null;
            do {
                String url = base + "?pageSize=300" + (page != null ? "&pageToken=" + URLEncoder.encode(page, "UTF-8") : "");
                JSONObject o = new JSONObject(http("GET", url, null, null, tok));
                JSONArray docs = o.optJSONArray("documents");
                if (docs != null) {
                    for (int i = 0; i < docs.length(); i++) {
                        JSONObject d = docs.getJSONObject(i);
                        String name = d.getString("name");
                        JSONObject f = d.optJSONObject("fields");
                        if (f == null) f = new JSONObject();
                        Note n = new Note();
                        n.id = name.substring(name.lastIndexOf('/') + 1);
                        n.title = str(f, "title");
                        n.body = str(f, "body");
                        n.created = num(f, "created");
                        n.updated = num(f, "updated");
                        remote.add(n);
                    }
                }
                page = o.optString("nextPageToken", null);
                if (page != null && page.isEmpty()) page = null;
            } while (page != null);

            Store.merge(c, remote);
            auth(c).edit().putLong("lastSync", System.currentTimeMillis()).apply();
        }
    }

    public static long lastSync(Context c) {
        return auth(c).getLong("lastSync", 0);
    }

    /** Readable message for an error. */
    public static String message(Exception e) {
        String m = e.getMessage() == null ? e.toString() : e.getMessage();
        if (m.contains("INVALID_LOGIN_CREDENTIALS") || m.contains("INVALID_PASSWORD") || m.contains("EMAIL_NOT_FOUND"))
            return "Wrong email or password. Set the phone app password in the web notepad first.";
        if (m.contains("PASSWORD_LOGIN_DISABLED") || m.contains("OPERATION_NOT_ALLOWED"))
            return "Email/Password sign-in is turned off in Firebase Authentication.";
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.SocketTimeoutException)
            return "No connection. Changes are kept on the phone.";
        return m;
    }
}

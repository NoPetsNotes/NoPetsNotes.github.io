package lt.nopets.notes;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class MainActivity extends Activity {
    private final List<Note> notes = new ArrayList<>();
    private Adapter adapter;
    private TextView status;
    private boolean syncing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);

        ListView list = findViewById(R.id.notes);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) ->
                startActivity(new Intent(this, EditActivity.class).putExtra(EditActivity.EXTRA_ID, notes.get(pos).id)));

        findViewById(R.id.newnote).setOnClickListener(v ->
                startActivity(new Intent(this, EditActivity.class).putExtra(EditActivity.EXTRA_NEW, true)));
        findViewById(R.id.signout).setOnClickListener(v -> {
            Api.signOut(this);
            Store.refreshWidgets(this);
            show();
        });
        findViewById(R.id.signin).setOnClickListener(v -> signIn());
        status.setOnClickListener(v -> sync());
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
        sync();
    }

    private void show() {
        boolean in = Api.signedIn(this);
        findViewById(R.id.login).setVisibility(in ? View.GONE : View.VISIBLE);
        findViewById(R.id.main).setVisibility(in ? View.VISIBLE : View.GONE);
        if (!in) status.setText("Not signed in");
        reload();
    }

    private void reload() {
        notes.clear();
        if (Api.signedIn(this)) notes.addAll(Store.notes(this));
        adapter.notifyDataSetChanged();
    }

    private void signIn() {
        String email = ((EditText) findViewById(R.id.email)).getText().toString().trim();
        String pw = ((EditText) findViewById(R.id.password)).getText().toString();
        if (email.isEmpty() || pw.isEmpty()) { status.setText("Enter your email and password."); return; }
        status.setText("Signing in…");
        Context app = getApplicationContext();
        new Thread(() -> {
            String err = null;
            try {
                Api.signIn(app, email, pw);
                Api.sync(app);
            } catch (Exception e) {
                err = Api.message(e);
            }
            final String msg = err;
            Store.refreshWidgets(app);
            runOnUiThread(() -> {
                ((EditText) findViewById(R.id.password)).setText("");
                show();
                status.setText(msg != null ? msg : syncedText());
            });
        }).start();
    }

    private void sync() {
        if (syncing || !Api.signedIn(this)) return;
        syncing = true;
        status.setText("Syncing…");
        Context app = getApplicationContext();
        new Thread(() -> {
            String err = null;
            try {
                Api.sync(app);
            } catch (Exception e) {
                err = Api.message(e);
            }
            final String msg = err;
            Store.refreshWidgets(app);
            runOnUiThread(() -> {
                syncing = false;
                if (isFinishing()) return;
                reload();
                status.setText(msg != null ? msg + " Tap to retry." : syncedText());
            });
        }).start();
    }

    private String syncedText() {
        long t = Api.lastSync(this);
        String who = Api.email(this);
        return (t > 0 ? "Synced " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(t)) : "Synced")
                + (who.isEmpty() ? "" : " · " + who);
    }

    private class Adapter extends BaseAdapter {
        @Override public int getCount() { return notes.isEmpty() ? 1 : notes.size(); }
        @Override public Object getItem(int i) { return notes.isEmpty() ? null : notes.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public boolean isEnabled(int i) { return !notes.isEmpty(); }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.list_item, parent, false);
            TextView title = v.findViewById(R.id.row_title);
            TextView time = v.findViewById(R.id.row_time);
            TextView body = v.findViewById(R.id.row_body);
            if (notes.isEmpty()) {
                title.setText("No notes yet");
                time.setText("");
                body.setText("Press New note to write one.");
                return v;
            }
            Note n = notes.get(i);
            title.setText(n.displayTitle());
            time.setText(n.updated > 0 ? DateUtils.getRelativeTimeSpanString(n.updated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) : "");
            String p = n.preview();
            body.setText(p.isEmpty() ? "No text" : p);
            return v;
        }
    }
}

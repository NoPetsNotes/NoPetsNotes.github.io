package lt.nopets.notes;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;

public class EditActivity extends Activity {
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_NEW = "new";

    private Note note;
    private boolean isNew;
    private boolean changed;
    private boolean deleted;
    private EditText title, body;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_edit);
        title = findViewById(R.id.edit_title);
        body = findViewById(R.id.edit_body);
        status = findViewById(R.id.edit_status);

        String id = state != null ? state.getString(EXTRA_ID) : getIntent().getStringExtra(EXTRA_ID);
        if (id != null) note = Store.get(this, id);
        if (note == null) {
            isNew = true;
            note = new Note();
            note.id = id != null ? id : Note.newId();
            note.created = note.updated = System.currentTimeMillis();
        }
        title.setText(note.title);
        body.setText(note.body);

        if (!Api.signedIn(this)) status.setText("Open the app to sign in");

        TextWatcher w = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { changed = true; }
        };
        title.addTextChangedListener(w);
        body.addTextChangedListener(w);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        findViewById(R.id.delete).setOnClickListener(v -> confirmDelete());

        if (isNew) {
            title.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        } else {
            pullLatest();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        save();
        out.putString(EXTRA_ID, note.id);
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
    }

    /** Fetch the newest version in case it was edited on the PC. */
    private void pullLatest() {
        if (!Api.signedIn(this)) return;
        status.setText("Syncing…");
        Context app = getApplicationContext();
        new Thread(() -> {
            String err = null;
            try { Api.sync(app); } catch (Exception e) { err = Api.message(e); }
            final String msg = err;
            Store.refreshWidgets(app);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                Note fresh = Store.get(this, note.id);
                if (fresh != null && !changed && fresh.updated > note.updated) {
                    note = fresh;
                    title.setText(fresh.title);
                    body.setText(fresh.body);
                    changed = false;
                }
                status.setText(msg != null ? msg : "Synced");
            });
        }).start();
    }

    private void save() {
        if (deleted || !changed) return;
        String t = title.getText().toString(), b = body.getText().toString();
        changed = false;
        if (isNew && t.trim().isEmpty() && b.trim().isEmpty()) return;
        note.title = t;
        note.body = b;
        note.updated = System.currentTimeMillis();
        note.dirty = true;
        isNew = false;
        Store.put(this, note);
        Store.refreshWidgets(this);
        pushInBackground();
    }

    private void pushInBackground() {
        Context app = getApplicationContext();
        new Thread(() -> {
            try { Api.sync(app); } catch (Exception ignored) { /* kept on phone, sent next time */ }
            Store.refreshWidgets(app);
        }).start();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setMessage("Delete this note? It disappears from all your devices.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    deleted = true;
                    if (!isNew) {
                        Store.delete(this, note.id);
                        Store.refreshWidgets(this);
                        pushInBackground();
                    }
                    finish();
                })
                .show();
    }
}

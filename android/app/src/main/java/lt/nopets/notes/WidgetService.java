package lt.nopets.notes;

import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** Supplies the rows of the widget's note list. */
public class WidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    static class Factory implements RemoteViewsFactory {
        private final Context c;
        private List<Note> notes = new ArrayList<>();

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }
        @Override public void onDestroy() { }

        @Override
        public void onDataSetChanged() {
            notes = Api.signedIn(c) ? Store.notes(c) : new ArrayList<>();
        }

        @Override public int getCount() { return notes.size(); }

        @Override
        public RemoteViews getViewAt(int i) {
            RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_item);
            if (i >= notes.size()) return rv;
            Note n = notes.get(i);
            rv.setTextViewText(R.id.item_title, n.displayTitle());
            String body = n.body.trim();
            rv.setTextViewText(R.id.item_body, body.isEmpty() ? "No text" : body);
            rv.setOnClickFillInIntent(R.id.item, new Intent().putExtra(EditActivity.EXTRA_ID, n.id));
            return rv;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int i) { return i < notes.size() ? notes.get(i).id.hashCode() : i; }
        @Override public boolean hasStableIds() { return true; }
    }
}

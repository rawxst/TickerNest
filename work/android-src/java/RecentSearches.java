package app.stocktracker.india;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static app.stocktracker.india.Ui.*;

/** A local history of symbols opened from search. Free-form queries are never stored. */
final class RecentSearches {
    private static final int LIMIT = 6;
    private static final String KEY = "recent_search_symbols";
    private static final Pattern SYMBOL = Pattern.compile("[A-Z0-9&.-]{1,20}");
    private final Activity activity;
    private final SharedPreferences preferences;
    private final ArrayList<String> recent = new ArrayList<>(LIMIT);

    RecentSearches(Activity activity) {
        this.activity = activity;
        preferences = Theme.preferences(activity);
        for (String symbol : preferences.getString(KEY,"").split(",")) {
            if (SYMBOL.matcher(symbol).matches() && !recent.contains(symbol)) recent.add(symbol);
            if (recent.size()==LIMIT) break;
        }
    }

    void record(String symbol) {
        if (symbol==null || !SYMBOL.matcher(symbol).matches() || recent.indexOf(symbol)==0) return;
        recent.remove(symbol);
        if (recent.size()==LIMIT) recent.remove(LIMIT-1);
        recent.add(0,symbol);
        preferences.edit().putString(KEY,String.join(",",recent)).apply();
    }

    void clear() {
        recent.clear();
        preferences.edit().remove(KEY).apply();
    }

    View header(Consumer<String> open) {
        LinearLayout panel = stack(activity);
        if (recent.isEmpty()) return panel;

        LinearLayout heading = row(activity);
        inset(heading,20,0);
        add(heading,icon(activity,"clock",MUTED,17),17,17);
        gap(heading,7);
        TextView title = text(activity,"Recent searches",14,MUTED,600);
        if (Build.VERSION.SDK_INT>=28) title.setAccessibilityHeading(true);
        add(heading,title,0,AUTO);
        TextView clearButton = text(activity,"Clear",14,ACCENT,650);
        clearButton.setContentDescription(Words.tr("Clear recent searches"));
        clearButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        clearButton.setMinWidth(dp(activity,48));
        clearButton.setMinHeight(dp(activity,48));
        tap(clearButton,0,16,()->{
            clear();
            panel.removeAllViews();
        });
        add(heading,clearButton,AUTO,AUTO);
        add(panel,heading,FILL,AUTO);

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = row(activity);
        inset(chips,20,0);
        for (String symbol : recent) {
            if (chips.getChildCount()>0) gap(chips,8);
            TextView chip = text(activity,symbol,14,ACCENT,700);
            chip.setGravity(Gravity.CENTER);
            inset(chip,15,8);
            chip.setMinWidth(dp(activity,48));
            chip.setMinHeight(dp(activity,48));
            tap(chip,LIGHT,24,()->open.accept(symbol));
            add(chips,chip,AUTO,AUTO);
        }
        scroll.addView(chips,AUTO,AUTO);
        add(panel,scroll,FILL,AUTO);
        gap(panel,6);
        return panel;
    }
}

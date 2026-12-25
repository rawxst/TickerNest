package app.stocktracker.india;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.icu.text.NumberFormat;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** Watchlist home screen widget and its last known good on-device quote snapshot. */
public final class MarketWidget extends AppWidgetProvider {
    private static final String EXTRA_SYMBOL = "widget_symbol";
    private static final int[] ROW = {R.id.stock_0,R.id.stock_1,R.id.stock_2};
    private static final int[] TICKER = {R.id.ticker_0,R.id.ticker_1,R.id.ticker_2};
    private static final int[] PRICE = {R.id.price_0,R.id.price_1,R.id.price_2};
    private static final int[] CHANGE = {R.id.change_0,R.id.change_1,R.id.change_2};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM HH:mm 'IST'",Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Kolkata"));
    private static Runnable pendingWatch;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widget_cache",Context.MODE_PRIVATE);
    }

    private static ComponentName name(Context c) { return new ComponentName(c,MarketWidget.class); }

    private static boolean valid(String symbol) {
        return symbol!=null && symbol.matches("[A-Z0-9&.-]{1,20}") && symbol.matches(".*[A-Z0-9].*");
    }

    /** Header taps have no symbol. Only widget row intents may select a stock. */
    public static String openSymbol(Intent intent) {
        if (intent==null || !PriceAlerts.SHOW_WATCHLIST.equals(intent.getAction())) return null;
        String symbol=intent.getStringExtra(EXTRA_SYMBOL);
        return valid(symbol) ? symbol : null;
    }

    private static PendingIntent open(Context c,int requestCode,String symbol) {
        Intent launch = new Intent(c,MainActivity.class).setAction(PriceAlerts.SHOW_WATCHLIST)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (symbol!=null) launch.putExtra(EXTRA_SYMBOL,symbol);
        // Extras aren't part of PendingIntent identity. Give each visible row a distinct code.
        return PendingIntent.getActivity(c,requestCode,launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean installed(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        return manager != null && manager.getAppWidgetIds(name(c)).length > 0;
    }

    public static void pin(Activity activity) {
        AppWidgetManager manager = AppWidgetManager.getInstance(activity);
        try {
            if (manager != null && manager.isRequestPinAppWidgetSupported()
                    && manager.requestPinAppWidget(name(activity),null,null)) return;
        } catch (IllegalStateException | SecurityException ignored) {}
        Toast.makeText(activity,"Long-press your home screen, open Widgets and choose Watchlist.",Toast.LENGTH_LONG).show();
    }

    private static JSONArray symbols(Collection<String> watchlist) {
        JSONArray symbols = new JSONArray();
        for (String symbol : watchlist) {
            if (valid(symbol)) symbols.put(symbol);
            if (symbols.length()==ROW.length) break;
        }
        return symbols;
    }

    static List<String> symbols(Context c) {
        List<String> symbols = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(prefs(c).getString("symbols","[]"));
            for (int i=0; i<list.length() && i<ROW.length; i++) {
                String symbol=list.getString(i);
                if (valid(symbol)) symbols.add(symbol);
            }
        } catch (JSONException ignored) {}
        return symbols;
    }

    public static void watch(Context c, Collection<String> watchlist) {
        prefs(c).edit().putString("symbols",symbols(watchlist).toString()).apply();
        // Keep the local save immediate. Merge rapid edits and let the heart or
        // Undo action paint before sending widget and scheduler IPC.
        if(pendingWatch!=null) return;
        Context app=c.getApplicationContext();
        pendingWatch=() -> {
            pendingWatch=null;
            if(installed(app)) {
                redraw(app);
                QuoteJob.schedule(app);
            }
        };
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(pendingWatch,64);
    }

    public static void save(Context c, JSONObject snapshot, Collection<String> watchlist) {
        if (snapshot == null || snapshot.optJSONObject("quotes")==null || snapshot.optBoolean("cached")) return;
        String base = Server.base(c);
        // Direct subscriber keys and data are scoped to the Activity session.
        if (base.isEmpty() && !"public".equals(snapshot.optString("feedType"))) {
            if (watchlist!=null) watch(c,watchlist);
            return;
        }
        SharedPreferences.Editor edit = prefs(c).edit();
        if (watchlist!=null) edit.putString("symbols",symbols(watchlist).toString());
        edit.putString("snapshot",snapshot.toString()).putString("base",base)
                .putLong("savedAt",System.currentTimeMillis()).apply();
        if (installed(c)) redraw(c);
    }

    public static JSONObject restore(Context c) {
        SharedPreferences cache = prefs(c);
        if (!Server.base(c).equals(cache.getString("base",""))) return null;
        String raw = cache.getString("snapshot",null);
        if (raw == null) return null;
        try {
            JSONObject data = new JSONObject(raw);
            if (data.optJSONObject("quotes")==null || data.optJSONObject("quotes").length()==0) return null;
            return data.put("cached",true).put("mode","cached").put("status","unknown")
                    .put("savedAt",cache.getLong("savedAt",0));
        } catch (JSONException invalid) {
            return null;
        }
    }

    static void merge(Context c, JSONObject fresh) {
        JSONObject current = restore(c);
        JSONObject newer = fresh.optJSONObject("quotes");
        if (newer==null || newer.length()==0) return;
        try {
            if (current!=null) {
                JSONObject recent = current.getJSONObject("quotes");
                for (java.util.Iterator<String> keys=newer.keys();keys.hasNext();) {
                    String key=keys.next();
                    JSONObject next = newer.optJSONObject(key);
                    JSONObject prior = recent.optJSONObject(key);
                    if (next!=null && (prior==null || next.optLong("asOf")>=prior.optLong("asOf"))) {
                        recent.put(key,next);
                    }
                }
                // Keep per-symbol timestamps. Untouched rows still belong to the older snapshot.
                current.remove("cached");
                current.remove("savedAt");
                current.put("mode","live");
            }
            save(c,current==null ? fresh : current,null);
        } catch (JSONException invalid) { /* Keep the prior usable snapshot. */ }
    }

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        redraw(c);
        QuoteJob.schedule(c);
    }

    @Override public void onDisabled(Context c) { QuoteJob.schedule(c); }

    private static CharSequence savedPrice(String amount) {
        SpannableString label = new SpannableString(amount+"\nSaved");
        int start=amount.length()+1;
        label.setSpan(new ForegroundColorSpan(0xFFFFC164),start,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new RelativeSizeSpan(.8f),start,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return label;
    }

    private static void redraw(Context c) {
        JSONObject data = restore(c);
        JSONObject prices = data==null ? null : data.optJSONObject("quotes");
        List<String> watch = symbols(c);
        RemoteViews views = new RemoteViews(c.getPackageName(),R.layout.watch_widget);
        String title=Theme.preferences(c).getString("active_list","Watchlist");
        views.setTextViewText(R.id.widget_name,title);
        views.setOnClickPendingIntent(R.id.watch_widget,open(c,2,null));
        views.setViewVisibility(R.id.widget_empty,watch.isEmpty() ? View.VISIBLE : View.GONE);
        NumberFormat price = NumberFormat.getNumberInstance(new Locale("en","IN"));
        price.setMinimumFractionDigits(2);
        price.setMaximumFractionDigits(2);
        long now = System.currentTimeMillis();
        long oldest = Long.MAX_VALUE;
        boolean unknownTime=false;
        for (int i=0;i<ROW.length;i++) {
            views.setViewVisibility(ROW[i],i<watch.size() ? View.VISIBLE : View.GONE);
            if (i>=watch.size()) continue;
            String ticker = watch.get(i);
            views.setOnClickPendingIntent(ROW[i],open(c,4100+i,ticker));
            boolean index = ticker.matches("NIFTY|BANKNIFTY|NIFTYIT|SENSEX");
            JSONObject quote = prices==null ? null : prices.optJSONObject(ticker);
            double amount = quote==null ? Double.NaN : quote.optDouble("price", Double.NaN);
            boolean available=Double.isFinite(amount) && amount>0;
            double change = available ? quote.optDouble("changePercent",Double.NaN) : Double.NaN;
            long asOf=available ? quote.optLong("asOf") : 0;
            boolean timed=asOf>0 && asOf<=now+5*60_000L;
            if (timed) oldest=Math.min(oldest,asOf);
            else if (available) unknownTime=true;
            boolean stale=available && (!timed || quote.optBoolean("lastKnown") || quote.optBoolean("cached")
                    || quote.optBoolean("stale") || now-asOf>45*60_000L);
            String label="NIFTY".equals(ticker) ? "NIFTY 50" : ticker;
            String amountText=available ? (index ? "" : "₹")+price.format(amount) : "—";
            String move=Double.isFinite(change) ? String.format(Locale.US,"%+.2f%%",change) : "—";
            views.setTextViewText(TICKER[i],label);
            views.setTextViewText(PRICE[i],stale ? savedPrice(amountText) : amountText);
            views.setTextViewText(CHANGE[i],move);
            views.setTextColor(CHANGE[i],change>0 ? 0xFF61DBB1 : change<0 ? 0xFFFF8B87 : 0xFFBDC3C9);
            String description=available ? (stale ? "Saved " : "")+amountText+", "+move
                    +(timed ? ", "+DATE.format(Instant.ofEpochMilli(asOf)) : ", time unknown") : "quote unavailable";
            views.setContentDescription(ROW[i],"Open "+label+", "+description);
        }
        String stamp = watch.isEmpty() ? "" : unknownTime ? "Time unknown" :
                oldest==Long.MAX_VALUE ? "No quotes" : DATE.format(Instant.ofEpochMilli(oldest));
        // Periodic widgets always show a snapshot, including between scheduled checks.
        views.setTextViewText(R.id.widget_time,oldest!=Long.MAX_VALUE && !unknownTime ? "Saved · "+stamp : stamp);
        String source=data==null ? "" : data.optString("provider","")+" "+data.optString("delayLabel","");
        views.setContentDescription(R.id.widget_time,stamp+" · "+source.trim());
        AppWidgetManager.getInstance(c).updateAppWidget(name(c),views);
    }
}

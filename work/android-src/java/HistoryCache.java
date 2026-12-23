package app.stocktracker.india;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Private, bounded chart snapshots. The caller only reads these as an explicitly labelled fallback. */
final class HistoryCache {
    private static final int LIMIT = 16, MAX_BYTES = 64 * 1024;
    private static final long MAX_AGE = 7L * 24 * 60 * 60 * 1000;
    private final Context app;
    private final SharedPreferences store;

    HistoryCache(Context context) {
        app = context.getApplicationContext();
        store = app.getSharedPreferences("chart_snapshots_v1", Context.MODE_PRIVATE);
    }

    private static boolean supported(String symbol, String range) {
        return symbol != null && symbol.matches("[A-Z0-9&.-]{1,20}") && range != null
                && range.matches("1W|1M|3M|1Y");
    }

    private static boolean usable(JSONArray points) {
        if (points == null || points.length() < 2 || points.length() > 366) return false;
        long previous = 0;
        for (int i = 0; i < points.length(); i++) {
            JSONObject point = points.optJSONObject(i);
            if (point == null) return false;
            long time = point.optLong("time");
            double price = point.optDouble("price");
            if (time <= previous || !Double.isFinite(price) || price <= 0) return false;
            previous = time;
        }
        return true;
    }

    private static boolean expired(long savedAt, long now) {
        return savedAt <= 0 || savedAt > now || now - savedAt >= MAX_AGE;
    }

    void put(String symbol, String range, JSONObject result) {
        if (!supported(symbol,range) || result == null || result.optBoolean("cached")
                || !"live".equals(result.optString("mode"))) return;
        String origin = Server.base(app);
        // Direct subscriber credentials and their data must stay in the current session.
        if (!(origin.isEmpty() ? "public" : "gdf").equals(result.optString("feedType"))) return;
        if (!symbol.equals(result.optString("symbol",symbol)) || !range.equals(result.optString("range",range))) return;
        JSONArray points = result.optJSONArray("points");
        if (!usable(points)) return;
        String payload;
        try {
            JSONObject snapshot = new JSONObject().put("points",points);
            JSONArray notes = result.optJSONArray("notes");
            if (notes != null) snapshot.put("notes",notes);
            payload = snapshot.toString();
        } catch (JSONException invalid) { return; }
        if (payload == null || payload.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) return;

        String key = symbol + "/" + range;
        long now = System.currentTimeMillis();
        SharedPreferences.Editor edit = store.edit();
        if (!origin.equals(store.getString("origin",null))) {
            edit.clear().putString("origin",origin);
        } else {
            // Each entry has a long timestamp and a separate JSON string. Eviction never parses other charts.
            int kept = 0;
            long oldest = Long.MAX_VALUE;
            String evict = null;
            for (Map.Entry<String,?> item : store.getAll().entrySet()) {
                String name = item.getKey();
                if (!(item.getValue() instanceof Long) || key.equals(name)) continue;
                long savedAt = (Long)item.getValue();
                if (expired(savedAt,now)) edit.remove(name).remove("data:"+name);
                else {
                    kept++;
                    if (savedAt < oldest) { oldest = savedAt; evict = name; }
                }
            }
            if (kept >= LIMIT && evict != null) edit.remove(evict).remove("data:"+evict);
        }
        edit.putLong(key,now).putString("data:"+key,payload).apply();
    }

    JSONObject get(String symbol, String range) {
        if (!supported(symbol,range) || !Server.base(app).equals(store.getString("origin",null))) return null;
        String key = symbol + "/" + range;
        long savedAt = store.getLong(key,0);
        if (savedAt == 0) return null;
        String payload = store.getString("data:"+key,null);
        if (!expired(savedAt,System.currentTimeMillis()) && payload != null) {
            try {
                JSONObject result = new JSONObject(payload);
                if (usable(result.optJSONArray("points"))) {
                    return result.put("savedAt",savedAt).put("mode","cached").put("cached",true);
                }
            } catch (JSONException invalid) { /* Remove the unusable snapshot below. */ }
        }
        store.edit().remove(key).remove("data:"+key).apply();
        return null;
    }

    void clear() { store.edit().clear().apply(); }
}

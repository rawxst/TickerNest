package app.stocktracker.india;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Future;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Fixed distribution builds use only the native HTTPS client. */
public final class MarketEngine {
    public interface Listener {
        void onReady(JSONObject previousStorage);
        void onDirectory(StockBook.Directory stocks);
        void onQuotes(JSONObject snapshot);
        void onHistory(String symbol, String range, JSONObject result);
        void onPreviews(Map<String,JSONObject> results);
        void onError(String message);
    }

    private final Activity activity;
    private final Listener listener;
    private final boolean fixed;
    private WebView web;
    private FeedSettings feeds;
    private boolean paused;
    private boolean destroyed;
    private int generation;
    private long loadStarted;
    private boolean ready;
    private boolean announced;
    private boolean migrated;
    private JSONObject oldStorage;
    private JSONArray featured;

    private int directoryTicket;
    private boolean directoryRunning;
    private long directoryExpires;
    private int quoteTicket;
    private boolean quoteRunning;
    private boolean quotePending;
    private String[] extraSymbols;
    private Set<String> inFlightSymbols;
    private int historyTicket;
    private boolean historyRunning;
    private boolean historyPending;
    private String historySymbol;
    private String historyRange;
    private int previewTicket;
    private String[] previewSymbols;
    private String previewOrigin;
    private Future<?> previewTask;

    public MarketEngine(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        fixed = !activity.getString(R.string.market_server).isEmpty();
    }

    @SuppressLint("SetJavaScriptEnabled")
    public void start() {
        if (destroyed || web != null || ready) return;
        if (fixed) {
            // Distribution builds contain neither web assets nor a fallback feed.
            generation++;
            ready=true;
            announceReady();
            return;
        }
        web = new WebView(activity);
        web.setVisibility(View.INVISIBLE);
        web.setFocusable(false);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setSupportMultipleWindows(false);

        feeds = new FeedSettings(activity, this::reload);
        web.setWebViewClient(new TrackerClient(activity.getAssets(), feeds));
        web.addJavascriptInterface(feeds, "FeedSettings");
        web.addJavascriptInterface(new Results(), "NativeEngine");
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        decor.addView(web, new ViewGroup.LayoutParams(1, 1));
        if (paused) web.onPause();
        reload();
    }

    private void reload() {
        if (destroyed || web == null) return;
        cancelPreview();
        generation++;
        ready = false;
        announced = false;
        directoryRunning = false;
        directoryExpires = 0;
        quoteRunning = false;
        historyRunning = false;
        quotePending = extraSymbols != null;
        historyPending = historySymbol != null;
        oldStorage = null;
        featured = null;
        loadStarted = SystemClock.elapsedRealtime();
        web.stopLoading();
        web.loadUrl(TrackerClient.ORIGIN + "/engine.html?generation=" + generation + "&migrate=" + (migrated ? "0" : "1"));
    }

    public void refresh(String[] requestedSymbols) {
        if (destroyed) return;
        Set<String> unique = new TreeSet<>();
        if (requestedSymbols != null) {
            for (String symbol : requestedSymbols) {
                if (symbol != null && symbol.matches("[A-Z0-9&.-]{1,20}")) unique.add(symbol);
            }
        }
        unique.removeAll(Arrays.asList(StockBook.FEATURED));
        extraSymbols = unique.toArray(new String[0]);
        // Fold rapid add/remove actions into at most one follow-up snapshot.
        quotePending = !quoteRunning || !inFlightSymbols.containsAll(unique);
        requestDirectory();
        requestQuotes();
    }

    public void history(String symbol, String range) {
        if (destroyed) return;
        if (historyRunning && symbol != null && symbol.equals(historySymbol) && range != null && range.equals(historyRange)) return;
        historyRunning = false;
        historyPending = false;
        if (symbol == null || !symbol.matches("[A-Z0-9&.-]{1,20}")
                || range == null || !range.matches("1D|1W|1M|3M|1Y")) {
            if (!paused) listener.onHistory(symbol, range, emptyHistory());
            historySymbol = null;
            historyRange = null;
            return;
        }
        historySymbol = symbol;
        historyRange = range;
        historyPending = true;
        requestHistory();
    }

    static String[] batchSymbols(Collection<String> symbols) {
        Set<String> batch = new LinkedHashSet<>();
        for (String symbol : symbols) {
            if (symbol != null && symbol.matches("[A-Z0-9&.-]{1,20}") && symbol.matches(".*[A-Z0-9].*"))
                batch.add(symbol);
            if (batch.size() == 12) break;
        }
        return batch.toArray(new String[0]);
    }

    // One request per visible group. Rescan the viewport on completion instead of
    // queuing rows which may have scrolled away before this batch finishes.
    public void previews(Collection<String> symbols) {
        if (!active() || previewSymbols != null || symbols.isEmpty()) return;
        String origin = Server.base(activity);
        if (origin.isEmpty() && feeds.usingSubscription()) return;
        String[] batch = batchSymbols(symbols);
        if (batch.length == 0) return;
        previewSymbols = batch;
        previewOrigin = origin;
        int id = ++previewTicket;
        if (origin.isEmpty()) {
            web.evaluateJavascript("window.TrackerEngine.previews(" + id + "," + new JSONArray(Arrays.asList(batch)) + ")", null);
        } else {
            String page = Integer.toString(generation);
            String route = "previews?symbols=" + android.net.Uri.encode(String.join(",",batch));
            previewTask = Server.pool.submit(() -> {
                if (Thread.currentThread().isInterrupted() || !origin.equals(Server.base(activity))) return;
                String data = "";
                try { data = Server.get(activity,route); } catch (Exception ignored) {}
                new Results().previews(page,id,data);
            });
        }
    }

    boolean pendingPreview(String symbol) {
        if(previewSymbols!=null)
            for(String key:previewSymbols) if(key.equals(symbol)) return true;
        return false;
    }

    public void cancelPreview() {
        if (previewTask != null) previewTask.cancel(true);
        previewTask = null;
        previewSymbols = null;
        previewOrigin = null;
    }

    public void configure() {
        if (!destroyed && feeds != null) feeds.configure();
    }

    public boolean subscribed() {
        return hosted() || (feeds != null && feeds.usingSubscription());
    }

    boolean hosted() { return !Server.base(activity).isEmpty(); }

    void reconnect() {
        cancelHistory();
        extraSymbols = null;
        reload();
    }

    void cancelHistory() {
        historySymbol = null;
        historyRange = null;
        historyPending = false;
        historyRunning = false;
    }

    public void pause() {
        if (destroyed || paused) return;
        paused = true;
        cancelPreview();
        quotePending = extraSymbols != null;
        historyPending |= historyRunning;
        quoteRunning = false;
        historyRunning = false;
        directoryRunning = false;
        if (web != null) web.onPause();
    }

    public void resume() {
        if (destroyed) return;
        paused = false;
        if (web == null && !fixed) return;
        if (web != null) web.onResume();
        if (!fixed && !ready && SystemClock.elapsedRealtime() - loadStarted > 10000) {
            reload();
            return;
        }
        announceReady();
        requestDirectory();
        requestQuotes();
        requestHistory();
    }

    public void destroy() {
        if (destroyed) return;
        destroyed = true;
        cancelPreview();
        if (web == null) return;
        web.stopLoading();
        web.removeJavascriptInterface("NativeEngine");
        web.removeJavascriptInterface("FeedSettings");
        if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        web = null;
        feeds = null;
    }

    private boolean active() {
        return !destroyed && !paused && ready && announced;
    }

    private boolean current(String page) {
        return !destroyed && Integer.toString(generation).equals(page);
    }

    private void announceReady() {
        if (destroyed || paused || !ready || announced) return;
        announced = true;
        if (featured != null && featured.length() > 0) {
            listener.onDirectory(StockBook.buildDirectory(featured));
        }
        featured = null;
        JSONObject storage = !migrated && oldStorage != null ? oldStorage : new JSONObject();
        oldStorage = null;
        migrated = true;
        listener.onReady(storage);
    }

    private void requestDirectory() {
        if (!active() || directoryExpires>SystemClock.elapsedRealtime() || directoryRunning) return;
        directoryRunning = true;
        if (hosted()) {
            int id=++directoryTicket;
            String page=Integer.toString(generation);
            Server.pool.execute(() -> {
                JSONArray data=null;
                try { data=Server.directory(activity); } catch (Exception ignored) {}
                deliverDirectory(page,id,data);
            });
            return;
        }
        web.evaluateJavascript("window.TrackerEngine.directory(" + (++directoryTicket) + ")", null);
    }

    private void requestQuotes() {
        if (!active() || !quotePending || quoteRunning) return;
        quotePending = false;
        quoteRunning = true;
        inFlightSymbols = new LinkedHashSet<>(Arrays.asList(extraSymbols));
        if (hosted()) {
            int id=++quoteTicket;
            String page=Integer.toString(generation);
            String[] requested=extraSymbols;
            Server.pool.execute(() -> {
                String data="";
                try { data=Server.quotes(activity,Arrays.asList(requested)).toString(); } catch (Exception ignored) {}
                new Results().quotes(page,id,data);
            });
            return;
        }
        JSONArray args = new JSONArray(Arrays.asList(extraSymbols));
        web.evaluateJavascript("window.TrackerEngine.refresh(" + (++quoteTicket) + "," + args + ")", null);
    }

    private void requestHistory() {
        if (!active() || !historyPending) return;
        historyPending = false;
        historyRunning = true;
        if (hosted()) {
            int id=++historyTicket;
            String page=Integer.toString(generation);
            String route="history?symbol="+android.net.Uri.encode(historySymbol)+"&range="+historyRange;
            Server.pool.execute(() -> {
                String data="";
                try { data=Server.get(activity,route); } catch (Exception ignored) {}
                new Results().history(page,id,data);
            });
            return;
        }
        web.evaluateJavascript("window.TrackerEngine.history(" + (++historyTicket) + ","
                + JSONObject.quote(historySymbol) + "," + JSONObject.quote(historyRange) + ")", null);
    }

    private static JSONObject object(String json) {
        if (json == null || json.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(json);
        } catch (JSONException invalid) {
            return new JSONObject();
        }
    }

    private static JSONArray array(String json) {
        if (json == null || json.isEmpty()) return new JSONArray();
        try {
            return new JSONArray(json);
        } catch (JSONException invalid) {
            return new JSONArray();
        }
    }

    private static JSONObject emptyHistory() {
        return object("{\"points\":[]}");
    }

    private static JSONObject previewData(JSONObject result, String symbol, boolean hosted) {
        if (result == null) return emptyHistory();
        JSONArray points = result.optJSONArray("points");
        if (!"live".equals(result.optString("mode")) || result.optBoolean("cached") || result.optBoolean("stale")
                || !(hosted ? "gdf" : "public").equals(result.optString("feedType"))
                || !symbol.equals(result.optString("symbol",symbol)) || !"1M".equals(result.optString("range","1M"))
                || points == null || points.length() < 2 || points.length() > 366) return emptyHistory();
        long previous = 0;
        for (int i=0; i<points.length(); i++) {
            JSONObject point = points.optJSONObject(i);
            if (point == null) return emptyHistory();
            double price = point.optDouble("price");
            long time = point.optLong("time");
            if (!Double.isFinite(price) || price <= 0 || time <= previous) return emptyHistory();
            previous = time;
        }
        return result;
    }

    static Map<String,JSONObject> previewBatch(JSONObject data, String[] requested, boolean hosted) {
        Map<String,JSONObject> results = new LinkedHashMap<>();
        for (String symbol : requested) results.put(symbol,previewData(data.optJSONObject(symbol),symbol,hosted));
        return results;
    }

    // The WebView bridge and hosted HTTP callback both run off the UI thread.
    // Only swap the completed index after verifying the page and request generation.
    private void deliverDirectory(String page,int ticket,JSONArray values) {
        StockBook.Directory directory=values!=null && values.length()>0 ? StockBook.buildDirectory(values) : null;
        activity.runOnUiThread(() -> {
            if (!current(page) || !active() || !directoryRunning || ticket != directoryTicket) return;
            directoryRunning=false;
            if (directory!=null) {
                directoryExpires=SystemClock.elapsedRealtime()+86400000L;
                listener.onDirectory(directory);
            }
        });
    }

    public final class Results {
        @JavascriptInterface
        public void ready(String page, String stored, String defaults) {
            activity.runOnUiThread(() -> {
                if (!current(page) || ready) return;
                ready = true;
                if (!migrated) oldStorage = object(stored);
                featured = array(defaults);
                announceReady();
                requestDirectory();
                requestQuotes();
                requestHistory();
            });
        }

        @JavascriptInterface
        public void directory(String page, int ticket, String payload) {
            deliverDirectory(page,ticket,array(payload));
        }

        @JavascriptInterface
        public void quotes(String page, int ticket, String payload) {
            JSONObject snapshot = object(payload);
            activity.runOnUiThread(() -> {
                if (!current(page) || !active() || !quoteRunning || ticket != quoteTicket) return;
                quoteRunning = false;
                if (quotePending) { requestQuotes(); return; }
                if ("live".equals(snapshot.optString("mode")) && snapshot.optJSONObject("quotes") != null
                        && !snapshot.optBoolean("cached") && !snapshot.optBoolean("stale")) {
                    listener.onQuotes(snapshot);
                } else {
                    listener.onError("Market quotes are temporarily unavailable.");
                }
            });
        }

        @JavascriptInterface
        public void history(String page, int ticket, String payload) {
            JSONObject result = object(payload);
            activity.runOnUiThread(() -> {
                if (!current(page) || !active() || !historyRunning || ticket != historyTicket) return;
                historyRunning = false;
                boolean invalid=hosted() && !HostedData.history(result,historySymbol,historyRange);
                listener.onHistory(historySymbol, historyRange, invalid || result.optJSONArray("points")==null ||
                        result.optBoolean("cached") || result.optBoolean("stale") ? emptyHistory() : result);
            });
        }

        @JavascriptInterface
        public void previews(String page, int ticket, String payload) {
            JSONObject data = payload != null && payload.length() <= 12 * 65536 ? object(payload) : new JSONObject();
            activity.runOnUiThread(() -> {
                if (!current(page) || !active() || previewSymbols == null || ticket != previewTicket) return;
                String[] requested = previewSymbols;
                String origin = previewOrigin;
                previewSymbols = null;
                previewOrigin = null;
                previewTask = null;
                if (!origin.equals(Server.base(activity))) return;
                listener.onPreviews(previewBatch(data,requested,!origin.isEmpty()));
            });
        }
    }
}

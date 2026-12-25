package app.stocktracker.india;

import android.animation.*;
import android.app.*;
import android.content.*;
import android.graphics.Insets;
import android.graphics.drawable.*;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static app.stocktracker.india.Ui.*;
import static app.stocktracker.india.StockBook.*;

public final class MainActivity extends Activity implements MarketEngine.Listener {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::refresh;
    private final Runnable refreshMissing = this::refreshMissingWatchlist;
    private final String[] titles = {"Markets","Watchlist","Alerts","Explore","Settings"};
    private final int[] positions = new int[5], offsets = new int[5];
    private Options options;
    private Explore explore;
    private boolean widgetEntry;
    private FrameLayout root, stage, tabContent;
    private LinearLayout tabShell;
    private TabBar tabBar;
    private final View[] navItems=new View[titles.length];
    private final View[] selectedItems=new View[titles.length];
    private final View[] selectedIcons=new View[titles.length];
    private final View[] normalItems=new View[titles.length];
    private LaunchView launch;
    private long startTime;
    private MarketEngine engine;
    private HistoryCache historyCache;
    private WatchControls watch;
    private Dashboard dashboard;
    private RecentSearches recents;
    private StockBook book;
    private PriceAlerts alerts;
    private boolean ready, busy, searching, alertPicker;
    private boolean offlineStart;
    private String selected, query = "", error;
    private boolean listening;
    private final Runnable connectionChanged=() -> {
        if(!listening || isDestroyed() || (!ready && !offlineStart)) return;
        if(!connected()) {
            if(!"Offline".equals(error)) onError("Offline");
        } else if(!busy && error!=null) refresh();
    };
    private final ConnectivityManager.NetworkCallback networkEvents=new ConnectivityManager.NetworkCallback() {
        private void check() {
            main.removeCallbacks(connectionChanged);
            main.postDelayed(connectionChanged,450);
        }
        @Override public void onLost(Network network) { check(); }
        @Override public void onCapabilitiesChanged(Network network,NetworkCapabilities capabilities) {
            if(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) check();
        }
    };
    private int tab, filter, index;
    private int layoutWidth;
    private String range = "1M";

    private TextView resultTitle, notes;
    private View snack;
    private LinearLayout details, stats;
    private ChartPanel chart;
    private String plottedKey;
    private boolean refreshingSavedChart;

    // Keep each visited tab's views and scroll position until its layout changes.
    // Search and stock detail screens are temporary and never enter the tab array.
    private final class Page {
        LinearLayout screen, hero, watchHeader, alertBody, empty;
        TextView status, warning, sparkLabel;
        String plottedIndex;
        Segments indices;
        RefreshButton refreshIcon;
        View lamp;
        ListView list;
        ScrollView scroll;
        FrameLayout spark;
        Symbols adapter;
        boolean dirty, showingSaved, sparkLoaded;
    }
    private final Page[] pages = new Page[titles.length];
    private Page page = new Page();

    private final Map<String,JSONObject> series = new HashMap<>();
    private static final class Trend {
        final double[] prices;
        final long expires;
        Trend(JSONArray points) {
            prices=ChartSeries.parse(points,false).prices;
            expires=SystemClock.elapsedRealtime()+(prices.length<2 ? 120000 : 900000);
        }
    }
    private final android.util.LruCache<String,Trend> trends=new android.util.LruCache<>(64);
    private final android.util.LruCache<String,Integer> logoIds=new android.util.LruCache<>(128);
    private final Runnable nextPreview=this::loadPreview;
    private long seriesStartedAt;
    private int d(int dp) { return dp(this,dp); }
    private TextView label(String val,int sp,int color,int weight) { return text(this,val,sp,color,weight); }
    private LinearLayout col() { return stack(this); }
    private LinearLayout line() { return row(this); }
    private ImageView glyph(String name,int color,int size) { return icon(this,name,color,size); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        layoutWidth=getResources().getConfiguration().screenWidthDp;
        Theme.apply(this);
        CrashNote.install(getApplicationContext());
        startTime = SystemClock.uptimeMillis();
        book = new StockBook(this);
        recents=new RecentSearches(this);
        historyCache = new HistoryCache(this);
        watch = new WatchControls(this,book,() -> {
            positions[1]=offsets[1]=0;
            discard(1);
            render(false);
        });
        alerts = new PriceAlerts(this, this::alertsChanged);
        engine = new MarketEngine(this,this);
        dashboard=new Dashboard(this,engine,this::dashboardChanged);
        index=dashboard.openingIndex();
        options = new Options(this,book,engine,this::dataSheet,() -> {
            watch.resetFilter();
            positions[1]=offsets[1]=0;
            discard(1);
            discard(4);
            markStockPages();
            changeTab(1);
        },this::appearance,() -> {
            engine.cancelHistory();
            engine.cancelPreview();
            trends.evictAll();
            historyCache.clear();
            series.clear();
            discard(0);
            discard(1);
        },dashboard::show);
        explore = new Explore(this,book,this::open,() -> changeTab(4));
        root = new FrameLayout(this);
        stage = new FrameLayout(this);
        stage.setBackgroundColor(SURFACE);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            stage.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
                int margin = Math.max(0,(stage.getWidth()-safe.left-safe.right-d(660))/2);
                view.setPadding(safe.left+margin, safe.top, safe.right+margin, safe.bottom);
                return WindowInsets.CONSUMED;
            });
            stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                if (r-l != or-ol) v.requestApplyInsets();
            });
        }
        root.addView(stage,FILL,FILL);
        setContentView(root);
        widgetEntry = PriceAlerts.SHOW_WATCHLIST.equals(getIntent().getAction());
        tab = PriceAlerts.SHOW_ALERTS.equals(getIntent().getAction()) ? 2 :
                widgetEntry ? 1 : Theme.preferences(this).getInt("home",0);
        if(widgetEntry) {
            String tapped=MarketWidget.openSymbol(getIntent());
            if(book.saved.contains(tapped)) selected=tapped;
        }
        launch = new LaunchView(this);
        root.addView(launch,FILL,FILL);
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        systemBars(false);
        main.postDelayed(this::dismissLaunch,2900);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        // WebView initialization can block a cold UI thread. Finish the bar animation first.
        root.postOnAnimationDelayed(() -> {
            if (isDestroyed()) return;
            // Display the last matching snapshot before the data engine or server is ready.
            if (restoreSnapshot()) {
                offlineStart=!connected();
                busy=!offlineStart;
                book.seedFromCache();
                render(false);
                if (offlineStart) onError("Offline");
                else {
                    dismissLaunch();
                    root.postOnAnimationDelayed(() -> { if (!isDestroyed()) engine.start(); },250);
                }
                return;
            }
            render(false);
            engine.start();
        }, ValueAnimator.areAnimatorsEnabled() ? LaunchView.INTRO_DURATION_MS : 0);
    }

    private void systemBars(boolean light) {
        light = light && !Theme.dark(this);
        if(Build.VERSION.SDK_INT<35) {
            getWindow().setStatusBarColor(light ? WHITE : COAL);
            getWindow().setNavigationBarColor(light ? WHITE : COAL);
        }
        if(Build.VERSION.SDK_INT<30) getWindow().getDecorView().setSystemUiVisibility(light ?
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(light ? mask : 0,mask);
        }
    }

    private void appearance() {
        rememberScroll();
        resetPages();
        if(tabShell!=null) stage.removeView(tabShell);
        tabShell=null;
        Theme.apply(this);
        stage.setBackgroundColor(SURFACE);
        systemBars(launch==null);
        render(false);
    }

    private void dashboardChanged() {
        index=dashboard.openingIndex();
        filter=0;
        positions[0]=offsets[0]=positions[1]=offsets[1]=0;
        if(!dashboard.mini) {
            engine.cancelPreview();
            trends.evictAll();
        }
        discard(0);
        discard(1);
        render(false);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        boolean resized=layoutWidth!=config.screenWidthDp;
        layoutWidth=config.screenWidthDp;
        if (stage!=null && (resized || (SURFACE==WHITE)==Theme.dark(this))) appearance();
    }

    @Override protected void onActivityResult(int code,int result,Intent intent) {
        super.onActivityResult(code,result,intent);
        if (result==RESULT_OK && intent!=null && intent.getData()!=null) options.document(code,intent.getData());
    }

    private void dismissLaunch() {
        if (launch == null) return;
        View overlay = launch;
        launch = null;
        systemBars(true);
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        overlay.animate().alpha(0).setDuration(245).withEndAction(() -> root.removeView(overlay)).start();
        main.postDelayed(this::prepareWatchlist,350);
        if (!widgetEntry && !PriceAlerts.SHOW_ALERTS.equals(getIntent().getAction())) options.welcome();
    }

    @Override public void onReady(JSONObject old) {
        rememberScroll();
        resetPages();
        trends.evictAll();
        dashboard.resetCoverage();
        index=dashboard.openingIndex();
        book.migrate(old.optJSONArray("watchlist"));
        alerts.migrate(old.optString("alerts","[]"));
        if (ready) {
            book.snapshot = new JSONObject();
            book.quotes = new JSONObject();
            alerts.check(null);
            series.clear();
            error = null;
            if (selected != null && ("SENSEX".equals(selected) || "NIFTYIT".equals(selected))) selected = null;
        }
        ready = true;
        busy = true;
        if (book.quotes.length()==0) restoreSnapshot();
        if (!searching || selected != null) render(false);
        refresh();
    }

    private boolean connected() {
        ConnectivityManager network=getSystemService(ConnectivityManager.class);
        return network!=null && network.getActiveNetwork()!=null;
    }

    private boolean restoreSnapshot() {
        JSONObject cached = MarketWidget.restore(this);
        if (cached!=null && cached.optJSONObject("quotes")!=null && (!engine.subscribed() || engine.hosted())
                && Server.base(this).equals(cached.optString("sourceHost",""))) {
            book.snapshot=cached;
            book.quotes=cached.optJSONObject("quotes");
            error="Cached";
            return true;
        }
        return false;
    }

    @Override public void onDirectory(StockBook.Directory entries) {
        book.replaceDirectory(entries);
        markStockPages();
        if(ready && dashboard.applyCoverage(book)) {
            index=dashboard.openingIndex();
            boolean visible=page==pages[0];
            discard(0);
            if(visible) { render(false); return; }
        }
        if (ready && page.adapter != null) populate();
    }

    private void refresh() {
        main.removeCallbacks(poll);
        if(!connected()) { onError("Offline"); return; }
        if(offlineStart) {
            offlineStart=false;
            busy=true;
            statusLine();
            engine.start();
            return;
        }
        LinkedHashSet<String> extra = new LinkedHashSet<>(book.saved);
        Collections.addAll(extra,alerts.symbols());
        if (selected != null) extra.add(selected);
        busy = true;
        engine.refresh(extra.toArray(new String[0]));
        statusLine();
    }

    private void manualRefresh() {
        if(busy) return;
        refresh();
        requestChart(true);
    }

    @Override public void onQuotes(JSONObject data) {
        error = null;
        busy = false;
        JSONObject received=data.optJSONObject("quotes");
        if(received==null || received.length()==0) { onError("Empty response"); return; }
        book.update(data,selected);
        MarketWidget.save(this,data,book.saved);
        // An omitted quote may remain on screen, but it cannot trigger an alert.
        alerts.check(received);
        long now = SystemClock.elapsedRealtime();
        boolean expired = seriesStartedAt != 0 && now - seriesStartedAt > (engine.subscribed() ? 120000 : 900000);
        if (expired) series.clear();
        if (expired || seriesStartedAt == 0) seriesStartedAt = now;
        markStockPages();
        updateScreen();
        JSONObject last=series.get(chartSymbol()+"/"+period());
        if (expired || page.showingSaved || (selected != null && "1D".equals(range)) ||
                last==null || last.optJSONArray("points").length()==0) requestChart(true);
        main.removeCallbacks(poll);
        main.postDelayed(poll,Math.max(5000,data.optLong("refreshMs",60000)));
        main.postAtTime(this::dismissLaunch, startTime + 1100);
    }

    @Override public void onError(String message) {
        busy = false;
        error = message;
        alerts.check(null);
        markStockPages();
        updateScreen();
        if(chart!=null && !connected() && !page.showingSaved) requestChart(false);
        main.removeCallbacks(poll);
        main.postDelayed(poll,30000);
        dismissLaunch();
    }

    private void updateScreen() {
        page.dirty=false;
        statusLine();
        if (details != null) drawDetails();
        if (page.hero != null) drawHero();
        if (tab==3 && selected==null && !searching) explore.refresh();
        if (page.adapter != null) populate();
    }

    private String indexSymbol() {
        String[] symbols=dashboard.symbols();
        return index<symbols.length ? symbols[index] : null;
    }

    private boolean showMiniCharts() {
        android.content.res.Configuration config=getResources().getConfiguration();
        return dashboard.mini && config.screenWidthDp>=350*Math.max(1f,config.fontScale) && config.fontScale<=1.2f &&
                !offlineStart && canSaveHistory();
    }

    private void queuePreviews() {
        main.removeCallbacks(nextPreview);
        if(page.list!=null && !searching && showMiniCharts() && ready && error==null)
            main.postDelayed(nextPreview,240);
    }

    // Never request a history for a hidden tab, off-screen row or stale quote.
    private void loadPreview() {
        if(!ready || busy || error!=null || searching || page.list==null || !page.list.isShown() || !showMiniCharts()) return;
        Set<String> missing=new LinkedHashSet<>();
        long now=SystemClock.elapsedRealtime();
        for(int i=0;i<page.list.getChildCount();i++) {
            View child=page.list.getChildAt(i);
            if(!(child instanceof StockRow) || child.getBottom()<=0 || child.getTop()>=page.list.getHeight()) continue;
            StockRow row=(StockRow)child;
            String symbol=row.bound;
            if(row.mini==null || symbol==null || book.quote(symbol)==null || book.stale(symbol)) continue;
            Trend prior=trends.get(symbol);
            if(prior==null || prior.expires<=now) missing.add(symbol);
        }
        engine.previews(missing);
        if(!missing.isEmpty()) {
            for(int i=0;i<page.list.getChildCount();i++) {
                View child=page.list.getChildAt(i);
                if(!(child instanceof StockRow)) continue;
                StockRow row=(StockRow)child;
                if(row.mini!=null && engine.pendingPreview(row.bound)) row.mini.loading();
            }
        }
    }

    @Override public void onPreviews(Map<String,JSONObject> results) {
        for(Map.Entry<String,JSONObject> item : results.entrySet()) {
            String symbol=item.getKey();
            trends.put(symbol,new Trend(item.getValue().optJSONArray("points")));
        }
        for(int slot=0;slot<2;slot++) {
            Page owner=pages[slot];
            if(owner==null || owner.list==null) continue;
            for(int i=0;i<owner.list.getChildCount();i++) {
                View child=owner.list.getChildAt(i);
                if(child instanceof StockRow && results.containsKey(((StockRow)child).bound))
                    ((StockRow)child).bindTrend();
            }
        }
        queuePreviews();
    }

    private String chartSymbol() { return selected != null ? selected : page.hero == null ? null : indexSymbol(); }
    private String period() { return selected == null ? "1M" : range; }

    private void requestChart(boolean force) {
        String s = chartSymbol();
        if(s==null || (!force && page.hero!=null && page.sparkLoaded && !page.showingSaved)) return;
        if(offlineStart || !connected()) {
            refreshingSavedChart=false;
            displayChart(fallback(s,period()));
            return;
        }
        String key = s + "/" + period();
        if (!force && series.containsKey(key) && series.get(key).optJSONArray("points").length()>0) {
            refreshingSavedChart=false;
            displayChart(series.get(key));
            return;
        }
        if (chart != null && !key.equals(plottedKey)) {
            refreshingSavedChart=false;
            JSONObject saved=fallback(s,period());
            if(saved.optBoolean("cached")) {
                refreshingSavedChart=true;
                displayChart(saved);
            }
            else {
                plottedKey = null;
                chart.setLoading();
                notes.setText(Words.tr("Loading price history…"));
            }
        }
        if(ready) engine.history(s,period());
    }

    private boolean canSaveHistory() { return !engine.subscribed() || engine.hosted(); }

    private JSONObject fallback(String symbol,String range) {
        JSONObject stored=canSaveHistory() ? historyCache.get(symbol,range) : null;
        return stored!=null ? stored : new JSONObject();
    }

    private void compareHistory(String symbol,String interval) {
        // A saved primary chart is only a placeholder. Starting a peer fetch now
        // would supersede its live request on the shared detail channel.
        if(refreshingSavedChart) return;
        if(!offlineStart && connected()) { engine.history(symbol,interval); return; }
        ChartPanel target=chart;
        main.post(()-> {
            if(target==chart) target.handleComparison(symbol,interval,fallback(symbol,interval));
        });
    }

    @Override public void onHistory(String s,String period,JSONObject result) {
        JSONArray points = result.optJSONArray("points");
        boolean available=points!=null && points.length()>0;
        if(available && canSaveHistory()) historyCache.put(s,period,result);
        JSONObject visible=available ? result : fallback(s,period);
        if(chart!=null && chart.handleComparison(s,period,visible)) return;
        if (points != null && !"1D".equals(period)) {
            if (series.size() >= 50) series.clear();
            series.put(s + "/" + period,result);
            if ("1M".equals(period) && s.equals(indexSymbol()) && page!=pages[0]) dirty(0);
        }
        if (s != null && s.equals(chartSymbol()) && period.equals(period())) {
            refreshingSavedChart=false;
            displayChart(visible);
        }
    }

    private void displayChart(JSONObject result) {
        JSONArray points = result.optJSONArray("points");
        String key = chartSymbol() + "/" + period();
        page.showingSaved=result.optBoolean("cached");
        if (chart == null) {
            if (page.spark != null) {
                page.sparkLoaded=true;
                drawSpark(points==null ? new JSONArray() : points);
                page.sparkLabel.setText(Words.tr(page.showingSaved ? "Saved chart" : "1 month"));
            }
            return;
        }
        plottedKey = key;
        if (points==null || points.length()==0) {
            boolean offline=offlineStart || !connected();
            chart.clear(Words.tr(offline ? "No saved chart for this period" : "No price history for this period"));
            notes.setText(Words.tr(offline ? "Connect to load price history" : "Try another range or refresh."));
            return;
        }
        chart.setSeries(selected,points,range,book.index(selected),ACCENT);
        String note = "1D".equals(range) ? (engine.subscribed() ? "Intraday prices" :
                "Opening price and snapshots collected while the app is open.") : "Daily closing prices";
        if (engine.subscribed() && "1Y".equals(range)) note = "Weekly closing prices";
        JSONArray more = result.optJSONArray("notes");
        if (more != null && more.length()>0) {
            note = more.optString(0);
            for (int i=1;i<more.length();i++) note += " " + more.optString(i);
        }
        notes.setText((page.showingSaved ? Words.tr("Saved chart")+" · "+when(result.optLong("savedAt"))+"\n" : "")
                +Words.tr(note));
    }

    @Override protected void onResume() {
        super.onResume();
        ConnectivityManager connectivity=getSystemService(ConnectivityManager.class);
        if(connectivity!=null && !listening) {
            try {
                connectivity.registerDefaultNetworkCallback(networkEvents,main);
                listening=true;
            } catch(RuntimeException unavailable) { /* The ordinary refresh timer is still active. */ }
        }
        engine.resume();
        alerts.refreshNotificationState();
        if (ready || offlineStart) refresh();
    }

    @Override protected void onPause() {
        if(tabBar!=null) tabBar.finishMotion();
        if(listening) {
            listening=false;
            getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkEvents);
        }
        main.removeCallbacks(connectionChanged);
        main.removeCallbacks(poll);
        main.removeCallbacks(refreshMissing);
        main.removeCallbacks(nextPreview);
        engine.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        engine.destroy();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if (code == PriceAlerts.NOTIFICATION_PERMISSION_REQUEST) alerts.permissionResult();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (PriceAlerts.SHOW_ALERTS.equals(intent.getAction())) changeTab(2);
        if (PriceAlerts.SHOW_WATCHLIST.equals(intent.getAction())) {
            watch.resetFilter();
            discard(1);
            changeTab(1);
            String tapped=MarketWidget.openSymbol(intent);
            if(book.saved.contains(tapped)) open(tapped);
        }
    }

    @Override public void onBackPressed() { back(); }

    private void back() {
        if (selected != null) {
            selected = null;
            render(true);
        } else if (searching) {
            hideKeys();
            searching = false;
            render(true);
        } else if (tab != 0) changeTab(0);
        else finish();
    }

    private void rememberScroll() {
        if (!searching && selected == null && page.list != null && page.list.getChildCount()>0) {
            positions[tab] = page.list.getFirstVisiblePosition();
            offsets[tab] = page.list.getChildAt(0).getTop();
        }
    }

    private void changeTab(int next) {
        boolean animate=tab!=next && launch==null && selected==null && !searching;
        rememberScroll();
        if(searching) hideKeys();
        tab = next;
        searching = false;
        selected = null;
        render(animate);
        if (tab == 1) refreshMissingWatchlist();
    }

    private void refreshMissingWatchlist() {
        main.removeCallbacks(refreshMissing);
        for (String s : book.saved) if (book.quote(s)==null) { refresh(); break; }
    }

    private void hideKeys() { getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0); }

    private void search(boolean forAlert) {
        rememberScroll();
        searching = true;
        query = "";
        alertPicker = forAlert;
        render(true);
    }

    private void open(String symbol) {
        rememberScroll();
        if(searching && !alertPicker && selected==null) recents.record(symbol);
        if(searching) hideKeys();
        if (searching && alertPicker) {
            searching = false;
            render(true);
            createAlert(symbol);
            return;
        }
        selected = symbol;
        range = "1M";
        if (book.quote(symbol) == null) refresh();
        render(true);
    }

    private void createAlert(String s) {
        alerts.open(s,book.name(s),error==null && !book.stale(s) ? book.field(s,"price") : Double.NaN,book.index(s));
    }

    private void alertsChanged() {
        if (page.alertBody != null) drawAlerts();
        else dirty(2);
        if (ready && !busy && error == null) {
            for (String symbol : alerts.symbols()) {
                if (book.quote(symbol)==null) { refresh(); break; }
            }
        }
    }

    private void dirty(int destination) {
        if (pages[destination]!=null) pages[destination].dirty=true;
    }

    private void markStockPages() {
        dirty(0);
        dirty(1);
        dirty(3);
    }

    private void discard(int destination) {
        Page old=pages[destination];
        if (old==null) return;
        if(tabBar!=null && old.screen.getVisibility()==View.VISIBLE) tabBar.finishMotion();
        tabContent.removeView(old.screen);
        pages[destination]=null;
        if(destination==3) explore.detach();
    }

    private void resetPages() {
        for(int i=0;i<pages.length;i++) discard(i);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_RUNNING_LOW) {
            trends.evictAll();
            for(int i=0;i<pages.length;i++) if(pages[i]!=page) discard(i);
        }
    }

    private void prepareWatchlist() {
        if(isDestroyed() || isFinishing() || !hasWindowFocus() || pages[1]!=null || page!=pages[0]) return;
        // Only the small watchlist is prepared ahead of time, after the launch animation.
        Looper.myQueue().addIdleHandler(()->{
            if(!isDestroyed() && hasWindowFocus() && pages[1]==null && page==pages[0]) {
                Page markets=page;
                try {
                    tab=1;
                    buildTab(false);
                } finally {
                    tab=0;
                    page=markets;
                }
            }
            return false;
        });
    }

    private void buildTab(boolean visible) {
        page=new Page();
        pages[tab]=page;
        LinearLayout screen=page.screen=new TabBar.Pane(this);
        screen.setBackgroundColor(SURFACE);
        if(Build.VERSION.SDK_INT>=28) screen.setAccessibilityPaneTitle(Words.tr(titles[tab]));
        if(!visible) screen.setVisibility(View.INVISIBLE);
        tabContent.addView(screen,FILL,FILL);
        toolbar(screen);
        if(tab==4) options.render(scroll(screen));
        else if(tab==3) explore.render(scroll(screen));
        else if(tab==2) {
            page.alertBody=scroll(screen);
            inset(page.alertBody,20,12);
            drawAlerts();
        } else stockPage(screen);
        statusLine();
    }

    private void render(boolean animate) {
        if(snack!=null) stage.removeView(snack);
        snack=null;
        TabBar.Pane outgoing=null;
        boolean returning=false;
        if(page.screen!=null) {
            page.screen.animate().cancel();
            page.screen.setTranslationY(0);
            page.screen.setAlpha(1);
            if(page.screen.getParent()==tabContent && tabContent!=null) {
                if(animate && selected==null && !searching && page!=pages[tab])
                    outgoing=(TabBar.Pane)page.screen;
                else {
                    tabBar.finishMotion();
                    page.screen.setVisibility(View.INVISIBLE);
                }
            } else {
                returning=page.screen.getParent()==stage;
                stage.removeView(page.screen);
            }
        }
        chart=null; details=null; stats=null; plottedKey=null;
        refreshingSavedChart=false;
        notes=null; resultTitle=null;
        if(selected==null && !searching) {
            if(tabShell==null) navigation();
            tabShell.setVisibility(View.VISIBLE);
            selectNavigation();
            if(pages[tab]==null) buildTab(true);
            else {
                page=pages[tab];
                if(page.dirty) {
                    updateScreen();
                    if(page.alertBody!=null) drawAlerts();
                } else statusLine();
                page.screen.setVisibility(View.VISIBLE);
            }
            tabBar.select(navItems[tab],selectedIcons[tab],page.screen,outgoing,animate);
            if(returning && animate) enter(page.screen,-6);
            requestChart(false);
            queuePreviews();
            return;
        }
        if(tabShell!=null) tabShell.setVisibility(View.INVISIBLE);
        page=new Page();
        LinearLayout screen=page.screen=col();
        screen.setBackgroundColor(SURFACE);
        stage.addView(screen,FILL,FILL);
        if(selected!=null) detailPage(screen);
        else searchPage(screen,animate);
        statusLine();
        requestChart(false);
        if(animate && selected!=null) enter(screen,14);
    }

    private LinearLayout scroll(LinearLayout parent) {
        ScrollView scroll = page.scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        add(parent,scroll,FILL,0);
        LinearLayout body = col();
        scroll.addView(body,FILL,AUTO);
        return body;
    }

    private void drawAlerts() {
        page.alertBody.removeAllViews();
        add(page.alertBody,alerts.content(() -> search(true)),FILL,AUTO);
    }

    private ImageView action(String icon,String title,Runnable clicked) {
        ImageView button = glyph(icon,INK,23);
        button.setContentDescription(title);
        inset(button,12,12);
        boolean primary="search".equals(icon) || "plus".equals(icon);
        if(primary) button.setColorFilter(SURFACE);
        tap(button,primary ? INK : "close".equals(icon) ? PAPER : 0,24,clicked);
        return button;
    }

    private void toolbar(LinearLayout screen) {
        LinearLayout head = line();
        inset(head,20,16);
        LinearLayout heading = col();
        TextView title=single(label(titles[tab],30,INK,700));
        title.setHorizontallyScrolling(false);
        title.setAutoSizeTextTypeUniformWithConfiguration(17,30,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        add(heading,title,FILL,AUTO);
        gap(heading,4);
        LinearLayout source = line();
        page.lamp = new View(this);
        add(source,page.lamp,7,7);
        gap(source,6);
        page.status = label("",12,MUTED,500);
        page.status.setMaxLines(2);
        page.status.setEllipsize(TextUtils.TruncateAt.END);
        // Leave room for the caret even when a network update changes the label.
        int actions=tab==0 ? 150 : tab==4 ? 50 : 100;
        page.status.setMaxWidth(d(Math.max(90,Math.min(660,layoutWidth)-40-actions-32)));
        add(source,page.status,AUTO,AUTO);
        gap(source,4);
        add(source,glyph("caret",MUTED,12),12,12);
        add(heading,source,AUTO,AUTO);
        tap(heading,0,12,this::dataSheet);
        add(head,heading,0,AUTO);
        gap(head,4);
        if (tab!=4) {
            if(tab==0) {
                add(head,action("sliders",Words.tr("Customize Markets"),dashboard::show),46,46);
                gap(head,4);
            }
            page.refreshIcon = new RefreshButton(this,"Refresh market data",this::manualRefresh);
            add(head,page.refreshIcon,46,46);
            gap(head,4);
            boolean looking = tab==0 || tab==3;
            add(head,action(looking ? "search" : "plus", looking ? "Search stocks" : tab==1 ?
                    "Add to watchlist" : "New price alert",() -> search(tab==2)),46,46);
        } else {
            add(head,action(Theme.dark(this) ? "day" : "night","Switch theme",options::toggleMode),46,46);
        }
        add(screen,head,FILL,AUTO);
        errorBar(screen);
    }

    private void errorBar(LinearLayout screen) {
        page.warning = label("",13,DOWN,600);
        inset(page.warning,14,11);
        page.warning.setGravity(Gravity.CENTER);
        tap(page.warning,alpha(DOWN,22),0,this::manualRefresh);
        add(screen,page.warning,FILL,AUTO);
    }

    private String delay() {
        return engine.hosted() ? book.snapshot.optString("delayLabel","Server feed") :
                engine.subscribed() ? "Global Datafeeds" : Words.tr("1–3 min delay");
    }

    private void statusLine() {
        if(page.refreshIcon!=null) page.refreshIcon.loading(busy);
        if (page.warning != null) {
            page.warning.setVisibility(error == null ? View.GONE : View.VISIBLE);
            if(error!=null) page.warning.setText(Words.tr(book.quotes.length()==0 ? (busy ? "Retrying…" : "Quotes unavailable  ·  Tap to retry")
                    : "Saved prices  ·  "+when(book.snapshot.optLong("asOf"))+(busy ? "  ·  Updating…" : "  ·  Retry")));
        }
        if (page.status == null) return;
        String state = book.snapshot.optString("status");
        boolean open = "open".equals(state);
        String word = open ? "Market open" : "closed".equals(state) ? "Market closed" :
                engine.hosted() ? book.snapshot.optString("provider","Markets") : "NSE";
        boolean updating=busy && (book.quotes.length()==0 || error!=null);
        int tint=updating ? ACCENT : error != null ? DOWN : open ? UP : MUTED;
        if(!Integer.valueOf(tint).equals(page.lamp.getTag())) {
            page.lamp.setBackground(bg(this,tint,4));
            page.lamp.setTag(tint);
        }
        long stamp=book.snapshot.optLong("asOf");
        boolean older=stamp>0 && System.currentTimeMillis()-stamp>45*60_000L;
        String label=updating ? Words.tr("Updating prices…") : error != null ? Words.tr("Feed unavailable") :
                older ? when(stamp) : Words.tr(word) + "  /  " + delay();
        if(!TextUtils.equals(page.status.getText(),label)) page.status.setText(label);
    }

    private View primary(String icon,String title,Runnable action) {
        LinearLayout button = line();
        button.setGravity(Gravity.CENTER);
        add(button,glyph(icon,ON_AMBER,22),22,22);
        gap(button,9);
        add(button,label(title,16,ON_AMBER,700),AUTO,AUTO);
        tap(button,AMBER,16,action);
        return button;
    }

    private void dataSheet() {
        if(engine.hosted()) { options.serverDialog(); return; }
        Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = col();
        GradientDrawable surface = bg(this,SURFACE,24);
        int r = d(24);
        surface.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        box.setBackground(surface);
        inset(box,22,22);
        LinearLayout head = line();
        add(head,label("Market data",23,INK,700),0,AUTO);
        add(head,action("close","Close",sheet::dismiss),44,44);
        add(box,head,FILL,AUTO);
        gap(box,14);
        add(box,label(engine.subscribed() ? "Global Datafeeds" : "NSE India",17,INK,650),FILL,AUTO);
        gap(box,5);
        add(box,label("Latest quote  ·  " + when(book.snapshot.optLong("asOf")),14,MUTED,500),FILL,AUTO);
        gap(box,16);
        String description = engine.subscribed() ?
                "Quotes refresh every 5 seconds. Exchange coverage and delays depend on your subscription." :
                "Prices refresh every minute with a 1–3 minute delay. SENSEX and faster quotes require a compatible Global Datafeeds subscription.";
        add(box,label(description,15,MUTED,450),FILL,AUTO);
        gap(box,22);
        add(box,primary("sliders",engine.subscribed() ? "Manage connection" : "Connect Global Datafeeds",() -> {
            sheet.dismiss();
            engine.configure();
        }),FILL,52);
        ScrollView panel = new ScrollView(this);
        panel.addView(box,FILL,AUTO);
        sheet.setContentView(panel);
        sheet.setCanceledOnTouchOutside(true);
        Window window = sheet.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setGravity(Gravity.BOTTOM);
        window.setWindowAnimations(android.animation.ValueAnimator.areAnimatorsEnabled() ? R.style.SheetMotion : 0);
        sheet.show();
        window.setLayout(FILL,AUTO);
    }

    private void navigation() {
        tabShell=col();
        tabContent=new FrameLayout(this);
        add(tabShell,tabContent,FILL,0);
        divider(tabShell);
        TabBar nav=tabBar=new TabBar(this);
        inset(nav,4,6);
        String[] icons = {"market","heart","bell","explore","settings"};
        for (int i : new int[]{0,1,3,2,4}) {
            final int dest = i;
            FrameLayout item=new FrameLayout(this);
            navItems[i]=item;
            normalItems[i]=navLabel(i,icons[i],false);
            selectedItems[i]=navLabel(i,icons[i]+"_on",true);
            item.addView(normalItems[i],FILL,FILL);
            item.addView(selectedItems[i],FILL,FILL);
            item.setContentDescription(Words.tr(titles[i]));
            // The selected icon provides feedback immediately. A long running ripple
            // on this persistent bar would keep redrawing after the page has changed.
            StateListDrawable feedback=new StateListDrawable();
            feedback.addState(new int[]{android.R.attr.state_pressed},bg(this,LIGHT,18));
            feedback.addState(new int[]{android.R.attr.state_focused},bg(this,PAPER,18));
            feedback.addState(new int[]{},new ColorDrawable(0));
            item.setBackground(feedback);
            item.setFocusable(true);
            item.setOnClickListener(v -> {
                if (dest!=tab) changeTab(dest);
                else if (page.list!=null) page.list.smoothScrollToPosition(0);
                else if (page.scroll!=null) page.scroll.smoothScrollTo(0,0);
            });
            add(nav,item,0,56);
        }
        add(tabShell,nav,FILL,AUTO);
        stage.addView(tabShell,FILL,FILL);
    }

    private LinearLayout navLabel(int slot,String icon,boolean active) {
        int color=active ? ACCENT : MUTED;
        LinearLayout body=col();
        body.setGravity(Gravity.CENTER);
        body.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ImageView image=glyph(icon,color,24);
        if(active) selectedIcons[slot]=image;
        inset(image,16,4);
        add(body,image,60,32);
        gap(body,2);
        TextView caption=single(label(titles[slot],11,color,active ? 750 : 550));
        caption.setGravity(Gravity.CENTER);
        add(body,caption,FILL,AUTO);
        return body;
    }

    private void selectNavigation() {
        for(int i=0;i<titles.length;i++) {
            navItems[i].setSelected(i==tab);
            normalItems[i].setVisibility(i==tab ? View.INVISIBLE : View.VISIBLE);
            selectedItems[i].setVisibility(i==tab ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void stockPage(LinearLayout screen) {
        page.list = makeList(screen);
        LinearLayout head = col();
        inset(head,20,0);
        if (tab==0) {
            if(dashboard.showIndex && indexSymbol()!=null) {
                gap(head,4);
                page.hero = col();
                add(head,page.hero,FILL,AUTO);
                drawHero();
                gap(head,16);
            }
            LinearLayout section = line();
            TextView stocks=single(label(dashboard.savedList ? "Watchlist" : "Stocks",20,INK,730));
            boolean stacked=layoutWidth<350 || (dashboard.savedList && layoutWidth<390) || getResources().getConfiguration().fontScale>1.12f || Words.language!=0;
            if(stacked) {
                add(head,stocks,FILL,AUTO);
                gap(head,8);
            } else add(section,stocks,0,AUTO);
            String[] labels = {"All","Gainers","Losers"};
            Segments filters=new Segments(this,labels,filter,false,choice->{
                if(filter==choice) return;
                filter=choice;
                positions[0]=offsets[0]=0;
                populate();
                page.list.setSelectionFromTop(0,0);
            },true);
            int span=Math.min(244,Math.max(204,layoutWidth-158));
            add(section,filters,stacked ? FILL : span,AUTO);
            add(head,section,FILL,AUTO);
            gap(head,6);
        } else {
            add(head,options.listHeader(),FILL,AUTO);
            page.watchHeader=col();
            add(head,page.watchHeader,FILL,AUTO);
        }
        if(showMiniCharts()) {
            LinearLayout legend=line();
            inset(legend,0,8);
            add(legend,single(label("Company",12,MUTED,600)),0,AUTO);
            TextView trend=single(label("1M trend",12,MUTED,600));
            trend.setGravity(Gravity.CENTER);
            add(legend,trend,miniWidth()+(narrow() ? 6 : 8),AUTO);
            TextView daily=single(label("Price · 1D",12,MUTED,600));
            daily.setGravity(Gravity.END);
            add(legend,daily,priceWidth()+4,AUTO);
            gap(legend,narrow() ? 38 : 47);
            add(head,legend,FILL,AUTO);
        }
        page.empty = col();
        add(head,page.empty,FILL,AUTO);
        page.list.addHeaderView(head,null,false);
        attachList();
        page.list.setSelectionFromTop(positions[tab],offsets[tab]);
    }

    private void drawHero() {
        page.sparkLoaded=false;
        String symbol = indexSymbol();
        if(page.indices==null) {
            page.hero.setBackground(bg(this,PANEL,24));
            page.hero.setClipToOutline(true);
            page.hero.setOnClickListener(v -> open(indexSymbol()));
            gap(page.hero,12);
            page.indices=new Segments(this,dashboard.indexNames(),index,true,slot->{
                if(slot==index) { open(indexSymbol()); return; }
                index=slot;
                drawHero();
                requestChart(false);
            });
            LinearLayout tabs=line();
            inset(tabs,12,0);
            add(tabs,page.indices,FILL,AUTO);
            add(page.hero,tabs,FILL,AUTO);
            gap(page.hero,12);
        } else {
            // Preserve selection animation and accessibility focus across quote updates.
            page.hero.removeViews(3,page.hero.getChildCount()-3);
            page.indices.select(index);
        }
        LinearLayout value = line();
        inset(value,20,0);
        LinearLayout numbers = col();
        TextView level = single(label(book.price(symbol),38,WHITE,640));
        level.setHorizontallyScrolling(false);
        level.setAutoSizeTextTypeUniformWithConfiguration(20,38,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        add(numbers,level,FILL,AUTO);
        gap(numbers,4);
        double delta = book.field(symbol,"changePercent");
        LinearLayout change = line();
        boolean waiting = book.quote(symbol)==null;
        TextView move = label(waiting ? (busy || (!ready && !offlineStart) ? "Updating…" : "Quote unavailable") :
                book.change(symbol,true),14,delta>0 ? MINT : delta<0 ? ROSE : WHITE,600);
        add(change,move,AUTO,AUTO);
        if (!waiting) {
            gap(change,8);
            add(change,label(book.stale(symbol) ? "Saved" : "1 day",12,PANEL_LABEL,500),AUTO,AUTO);
        }
        add(numbers,change,FILL,AUTO);
        add(value,numbers,0,AUTO);
        ImageView arrow = glyph("arrow",WHITE,22);
        inset(arrow,10,10);
        arrow.setBackground(bg(this,alpha(WHITE,18),20));
        add(value,arrow,40,40);
        add(page.hero,value,FILL,AUTO);
        if(page.plottedIndex!=null && !symbol.equals(page.plottedIndex)) enter(value,6);
        gap(page.hero,8);
        page.spark = new FrameLayout(this);
        add(page.hero,page.spark,FILL,84);
        LinearLayout footer = line();
        inset(footer,20,12);
        page.sparkLabel=single(label("1 month",12,PANEL_LABEL,500));
        add(footer,page.sparkLabel,0,AUTO);
        add(footer,label(waiting ? "" : when(book.asOf(symbol)),12,PANEL_LABEL,500),AUTO,AUTO);
        add(page.hero,footer,FILL,AUTO);
        JSONObject history = series.get(symbol+"/1M");
        if(offlineStart || !connected() || (history!=null && history.optJSONArray("points").length()==0))
            displayChart(fallback(symbol,"1M"));
        else if(history!=null) displayChart(history);
        else {
            JSONObject saved=fallback(symbol,"1M");
            if(saved.optBoolean("cached")) displayChart(saved);
            else drawSpark(null);
        }
    }

    private void drawSpark(JSONArray points) {
        page.spark.removeAllViews();
        if (points==null) {
            ProgressBar progress = new ProgressBar(this);
            progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(AMBER));
            page.spark.addView(progress,new FrameLayout.LayoutParams(d(24),d(24),Gravity.CENTER));
        } else if (points.length()<2) {
            TextView noData = label("History unavailable",13,WHITE,500);
            noData.setGravity(Gravity.CENTER);
            page.spark.addView(noData,FILL,FILL);
        } else {
            String symbol=indexSymbol();
            View graph = PriceChart.spark(this,points,AMBER,!symbol.equals(page.plottedIndex));
            page.plottedIndex=symbol;
            page.spark.addView(graph,FILL,FILL);
        }
    }

    private void searchPage(LinearLayout screen,boolean animate) {
        LinearLayout header = line();
        inset(header,12,10);
        add(header,action("back","Back",this::back),46,46);
        gap(header,8);
        LinearLayout field = line();
        field.setBackground(bg(this,PAPER,16));
        gap(field,12);
        add(field,glyph("search",MUTED,20),20,20);
        gap(field,8);
        EditText input = new EditText(this);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setHint(Words.tr(alertPicker ? "Choose a stock or index" : "Search stocks or indices"));
        input.setHintTextColor(MUTED);
        input.setTextColor(INK);
        input.setTextSize(16);
        input.setTypeface(getResources().getFont(R.font.dm_sans));
        input.setText(query);
        input.setSelection(query.length());
        add(field,input,0,48);
        ImageView clear = action("close","Clear search",() -> input.setText(""));
        clear.setVisibility(query.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        add(field,clear,46,46);
        add(header,field,0,AUTO);
        add(screen,header,FILL,AUTO);
        View recent=alertPicker ? null : recents.header(this::open);
        if(recent!=null) {
            recent.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
            add(screen,recent,FILL,AUTO);
        }
        resultTitle = label("",14,MUTED,600);
        inset(resultTitle,20,8);
        add(screen,resultTitle,FILL,AUTO);
        page.list = makeList(screen);
        attachList();
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence value,int start,int before,int count) {}
            @Override public void afterTextChanged(Editable value) {
                query=value.toString();
                if(recent!=null) recent.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
                clear.setVisibility(query.isEmpty() ? View.INVISIBLE : View.VISIBLE);
                populate();
                page.list.setSelection(0);
            }
        });
        input.setOnEditorActionListener((v,action,event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            if (!page.adapter.items.isEmpty()) open(page.adapter.items.get(0));
            else hideKeys();
            return true;
        });
        if(animate && ValueAnimator.areAnimatorsEnabled()) {
            field.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
                    if(v.getWidth()==0) return;
                    v.removeOnLayoutChangeListener(this);
                    int radius=v.getHeight()/2;
                    Animator unroll=ViewAnimationUtils.createCircularReveal(v,v.getWidth()-radius,radius,
                            radius,v.getWidth());
                    unroll.setInterpolator(EASE);
                    unroll.setDuration(285);
                    unroll.start();
                }
            });
            enter(page.list,10);
        }
        input.requestFocus();
        input.postDelayed(() -> {
            if (input.isAttachedToWindow()) getSystemService(InputMethodManager.class)
                    .showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
        },100);
    }

    private ListView makeList(LinearLayout screen) {
        ListView view = searching ? new ListView(this) : new MarketList();
        view.setDivider(null);
        view.setSelector(new ColorDrawable(0));
        view.setItemsCanFocus(true);
        view.setVerticalScrollBarEnabled(false);
        view.setClipToPadding(false);
        view.setPadding(0,0,0,d(14));
        add(screen,view,FILL,0);
        return view;
    }

    // Keep list flings native. The top edge owns only a deliberate downward pull.
    private final class MarketList extends ListView {
        private float origin, distance;
        private float firstX;
        private boolean tracking, pulling, armed;

        private void cancelListGesture(MotionEvent event) {
            MotionEvent cancel=MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }

        private void settle() {
            animate().cancel();
            if(ValueAnimator.areAnimatorsEnabled() && isShown() && getTranslationY()!=0) {
                animate().translationY(0).setDuration(330)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(.85f)).start();
            } else setTranslationY(0);
        }

        MarketList() {
            super(MainActivity.this);
            setOverScrollMode(OVER_SCROLL_ALWAYS);
            setOnScrollListener(new OnScrollListener() {
                public void onScrollStateChanged(AbsListView list,int state) {
                    if(list!=page.list) return;
                    if(state==SCROLL_STATE_IDLE) queuePreviews();
                    else main.removeCallbacks(nextPreview);
                }
                public void onScroll(AbsListView list,int first,int visible,int total) {}
            });
        }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            int action=event.getActionMasked();
            float dx=event.getRawX()-firstX, dy=event.getRawY()-origin;
            if(action==MotionEvent.ACTION_DOWN) {
                firstX=event.getRawX();
                origin=event.getRawY();
                tracking=!busy && !canScrollVertically(-1);
                armed=pulling=false;
                distance=0;
            }
            if(tracking && !pulling && (action==MotionEvent.ACTION_POINTER_DOWN ||
                    (action==MotionEvent.ACTION_MOVE && (dy < -d(8) || Math.abs(dx)>d(14))))) tracking=false;
            if(tracking && action==MotionEvent.ACTION_MOVE && !busy && page.list==this &&
                    page.refreshIcon!=null && (pulling || (dy>d(10) && dy>Math.abs(dx)*1.4f))) {
                if(!pulling) {
                    cancelListGesture(event);
                    pulling=true;
                    animate().cancel();
                    page.refreshIcon.animate().cancel();
                }
                distance=Math.max(0,dy-d(10));
                if(ValueAnimator.areAnimatorsEnabled()) {
                    setTranslationY(d(72)*(1f-(float)Math.exp(-distance/d(110))));
                    page.refreshIcon.setRotation(Math.min(295,295*distance/d(80)));
                }
                if(!armed && distance>=d(80)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                armed=distance>=d(80);
            }
            if(pulling) {
                if(action!=MotionEvent.ACTION_MOVE) {
                    boolean trigger=action==MotionEvent.ACTION_UP && armed && !busy &&
                            dy>=d(90) && page.list==this && !canScrollVertically(-1);
                    pulling=tracking=armed=false;
                    settle();
                    if(page.list==this && page.refreshIcon!=null) {
                        page.refreshIcon.animate().rotation(0).setDuration(165).start();
                        if(trigger) manualRefresh();
                    }
                }
                return true;
            }
            if(action==MotionEvent.ACTION_UP && tab==1 && Math.abs(dx)>d(80) &&
                    Math.abs(dy)<d(40) && book.lists.size()>1) {
                cancelListGesture(event);
                options.swipe(dx<0 ? 1 : -1);
                return true;
            }
            return super.dispatchTouchEvent(event);
        }
    }

    private void attachList() {
        page.adapter = new Symbols();
        if(tab==1 && !searching && watch.canReorder()) page.list.setOnDragListener((view,event)->{
            if(!(event.getLocalState() instanceof StockDrag) || page.list!=view) return false;
            StockDrag drag=(StockDrag)event.getLocalState();
            String symbol=drag.symbol;
            if(event.getAction()==DragEvent.ACTION_DRAG_LOCATION) {
                drag.follow(view,event.getY());
                if(event.getY()<d(48)) page.list.smoothScrollBy(-d(18),70);
                if(event.getY()>page.list.getHeight()-d(48)) page.list.smoothScrollBy(d(18),70);
            }
            if(event.getAction()==DragEvent.ACTION_DROP && book.saved.contains(symbol)) {
                int hit=page.list.pointToPosition((int)event.getX(),(int)event.getY());
                int pos=hit<0 ? book.saved.size()-1 : Math.max(0,hit-page.list.getHeaderViewsCount());
                book.move(symbol,pos);
                populate();
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            return true;
        });
        populate();
        page.list.setAdapter(page.adapter);
    }

    private void populate() {
        List<String> data = new ArrayList<>();
        TextView count=page.screen.findViewWithTag("list-count");
        if(count!=null) count.setText(String.valueOf(book.saved.size()));
        if (searching) {
            data = book.search(query,engine.subscribed());
            resultTitle.setText(data.isEmpty() ? (book.hasDirectory() ? "No matching stocks or indices" :
                    "Full directory unavailable  ·  " + (busy ? "Updating…" : "Tap to retry")) :
                    query.isEmpty() ? "Stocks and indices" : data.size() + (data.size()==1 ? " result" : " results"));
            resultTitle.setOnClickListener(v -> { if (!book.hasDirectory()) refresh(); });
        } else {
            if (tab==1) data=watch.populate(page.watchHeader);
            else {
                for (String s : dashboard.savedList ? book.saved : Arrays.asList(FEATURED)) {
                    double delta = book.field(s,"changePercent");
                    if (filter==0 || (filter==1 ? delta>0 : delta<0)) data.add(s);
                }
                if (filter!=0) book.sortChanges(data,filter!=1);
            }
            page.empty.removeAllViews();
            if (data.isEmpty()) {
                page.empty.setGravity(Gravity.CENTER_HORIZONTAL);
                gap(page.empty,50);
                boolean first=(tab==1 || dashboard.savedList) && book.saved.isEmpty();
                ImageView mark = glyph(first ? "heart_on" : "trend",ACCENT,32);
                mark.setBackground(bg(this,LIGHT,36));
                inset(mark,17,17);
                add(page.empty,mark,70,70);
                gap(page.empty,16);
                add(page.empty,label(first ? "Save your first stock" : "No matching stocks",20,INK,700),AUTO,AUTO);
                gap(page.empty,7);
                TextView hint = label(first ? "Tap a heart to add a stock to your watchlist." :
                        "Try a different filter.",14,MUTED,450);
                hint.setGravity(Gravity.CENTER);
                add(page.empty,hint,FILL,AUTO);
                if (first) {
                    gap(page.empty,24);
                    add(page.empty,primary("search","Find stocks",() -> search(false)),FILL,52);
                }
            }
        }
        page.adapter.items=data;
        page.adapter.notifyDataSetChanged();
        queuePreviews();
    }

    private View logo(String symbol) {
        FrameLayout tile = new FrameLayout(this);
        GradientDrawable boundary = bg(this,WHITE,13);
        boundary.setStroke(Math.max(1,d(1)),LINE);
        tile.setBackground(boundary);
        tile.setClipToOutline(true);
        Integer id=logoIds.get(symbol);
        if(id==null) {
            id=getResources().getIdentifier("company_" + symbol.toLowerCase(Locale.ROOT),"drawable",getPackageName());
            logoIds.put(symbol,id);
        }
        if (id!=0) {
            int size=d(dashboard.compact || narrow() ? 24 : 28);
            tile.addView(artwork(this,id),new FrameLayout.LayoutParams(size,size,Gravity.CENTER));
        } else if (book.index(symbol)) {
            tile.setBackground(bg(this,LIGHT,13));
            tile.addView(glyph("trend",ACCENT,25),new FrameLayout.LayoutParams(d(25),d(25),Gravity.CENTER));
        } else {
            String initials = symbol.substring(0,Math.min(2,symbol.length()));
            int color=INK;
            tile.setBackground(bg(this,PAPER,13));
            TextView mark = label(initials,15,color,750);
            mark.setGravity(Gravity.CENTER);
            tile.addView(mark,FILL,FILL);
        }
        return tile;
    }

    private FavoriteHeart heart(String s) {
        return new FavoriteHeart(this,book.name(s),book.saved.contains(s),() -> {
            int position=new ArrayList<>(book.saved).indexOf(s);
            boolean remove = book.saved.remove(s);
            if (!remove) {
                book.saved.add(s);
                if (snack!=null) stage.removeView(snack);
                if (book.quote(s)==null) {
                    main.removeCallbacks(refreshMissing);
                    main.postDelayed(refreshMissing,160);
                }
            } else {
                undo(s,position);
                if ((tab==1 || (tab==0 && dashboard.savedList)) && !searching && selected==null) {
                    populate();
                }
            }
            book.save();
            markStockPages();
        });
    }

    private void undo(String s,int position) {
        if (snack != null) stage.removeView(snack);
        LinearLayout panel = line();
        snack = panel;
        panel.setBackground(bg(this,PANEL,16));
        inset(panel,16,3);
        add(panel,single(label(s+" removed",14,WHITE,550)),0,AUTO);
        TextView link = label("Undo",15,AMBER,700);
        link.setGravity(Gravity.CENTER);
        tap(link,0,12,() -> {
            book.saved.add(s);
            book.move(s,position);
            markStockPages();
            stage.removeView(panel);
            if (page.adapter!=null) populate();
            else render(false);
        });
        add(panel,link,63,48);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(FILL,AUTO,Gravity.BOTTOM);
        p.setMargins(d(16),0,d(16),d(searching && selected==null ? 14 : 83));
        stage.addView(panel,p);
        enter(panel,12);
        main.postDelayed(() -> stage.removeView(panel),3400);
    }

    private final class Symbols extends BaseAdapter {
        final boolean searchResults=searching;
        final boolean picking=searching && alertPicker;
        final boolean movable=tab==1 && !searching && watch.canReorder();
        final boolean withMini=!searching && showMiniCharts();
        List<String> items = new ArrayList<>();
        public int getCount() { return items.size(); }
        public String getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i,View previous,ViewGroup parent) {
            String s = items.get(i);
            StockRow entry = previous instanceof StockRow ? (StockRow)previous : new StockRow(movable,withMini);
            entry.bind(s,searchResults,picking);
            return entry;
        }
    }

    private boolean narrow() { return layoutWidth<390; }
    private int miniWidth() { return Math.min(84,Math.max(48,(layoutWidth-234)/3)); }

    private int priceWidth() { return Math.round((narrow()?80:88)*getResources().getConfiguration().fontScale); }

    private final class StockRow extends LinearLayout {
        final LinearLayout content = line();
        final QuoteColumn prices=new QuoteColumn(MainActivity.this);
        final TextView name = label("",narrow()?14:15,INK,650), ticker = single(label("",12,MUTED,500));
        final TextView price = label("",narrow()?15:16,INK,700), change = label("",13,MUTED,650);
        final ImageView next = glyph("chevron",MUTED,19);
        private final MiniChart mini;
        private final boolean compact;
        private String bound;
        private FavoriteHeart favorite;
        StockRow(boolean movable,boolean withMini) {
            super(MainActivity.this);
            compact=dashboard.compact && !searching;
            setOrientation(VERTICAL);
            int pad=compact ? 4 : 8;
            content.setPadding(d(narrow()?16:20),d(pad),d(narrow()?6:12),d(pad));
            content.setMinimumHeight(d(compact ? 60 : 76));
            tap(content,0,0,() -> open(bound));
            if(movable) {
                content.setOnLongClickListener(v->{
                    if(v.getWidth()==0 || v.getHeight()==0) return false;
                    StockDrag drag=new StockDrag(v,bound);
                    return v.startDragAndDrop(ClipData.newPlainText("Reorder stock",bound),drag,drag,View.DRAG_FLAG_OPAQUE);
                });
            }
            LinearLayout title = col();
            name.setMaxLines(compact ? 1 : 2);
            ticker.setSingleLine(false);
            ticker.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            add(title,name,FILL,AUTO);
            if(!compact) {
                gap(title,3);
                add(title,ticker,FILL,AUTO);
            }
            gap(content,narrow()?8:10);
            add(content,title,0,AUTO);
            gap(content,narrow()?4:6);
            mini=withMini ? new MiniChart(MainActivity.this) : null;
            if(withMini) {
                add(content,mini,miniWidth(),compact ? 30 : 36);
                gap(content,narrow()?6:8);
                prices.setMinimumWidth(d(priceWidth()));
            }
            prices.setGravity(Gravity.END);
            inset(change,0,0);
            add(prices,price,AUTO,AUTO);
            gap(prices,4);
            add(prices,change,AUTO,AUTO);
            add(content,prices,AUTO,AUTO);
            add(content,next,20,20);
            gap(content,narrow()?4:7);
            add(this,content,FILL,AUTO);
            View divider = new View(MainActivity.this);
            divider.setBackgroundColor(LINE);
            LinearLayout.LayoutParams margins = new LinearLayout.LayoutParams(FILL,1);
            margins.setMargins(d(narrow()?60:compact?64:72),0,d(20),0);
            addView(divider,margins);
        }

        void bindTrend() {
            if(mini==null) return;
            Trend trend=trends.get(bound);
            double[] values=trend!=null && trend.expires>SystemClock.elapsedRealtime() &&
                    !book.stale(bound) && book.quote(bound)!=null ? trend.prices : null;
            if(values==null || values.length<2) {
                mini.bind(null,MUTED,null);
                return;
            }
            double first=values[0],last=values[values.length-1];
            String summary=Words.tr("1M trend")+" "+String.format(Locale.US,"%+.2f%%",(last/first-1)*100);
            mini.bind(values,last>first ? UP : last<first ? DOWN : MUTED,summary);
        }

        void bind(String s,boolean searchResults,boolean picking) {
            if (!s.equals(bound)) {
                if (bound!=null) content.removeViewAt(0);
                int size=d(compact ? 34 : narrow() ? 36 : 40);
                content.addView(logo(s),0,new LinearLayout.LayoutParams(size,size));
            }
            if (!s.equals(bound) || favorite.isSaved()!=book.saved.contains(s)) {
                if (favorite!=null) content.removeView(favorite);
                favorite = heart(s);
                add(content,favorite,48,48);
            }
            bound=s;
            favorite.setVisibility(picking ? GONE : VISIBLE);
            String display=book.name(s);
            boolean byTicker=!searchResults && !book.index(s) && !s.equals(display);
            name.setText(compact || byTicker ? s : display);
            name.setContentDescription(display+(compact && !s.equals(display) ? " · "+s : ""));
            bindTrend();
            String subtitle=book.index(s) ? book.identity(s) : byTicker ? display : s;
            if(s.equals(display) && !book.index(s)) {
                JSONObject info=book.info(s);
                subtitle=info!=null ? info.optString("exchange","NSE") :
                        book.quote(s)==null ? Words.tr(busy ? "Updating…" : "Quote unavailable") : "NSE";
            }
            ticker.setText(book.stale(s) ? Words.tr("Saved")+" · "+(byTicker ? display : s) : subtitle);
            boolean unknown = book.quote(s)==null && searchResults;
            next.setVisibility(unknown || picking ? VISIBLE : GONE);
            prices.setVisibility(unknown || picking ? GONE : VISIBLE);
            boolean loading = book.quote(s)==null && busy && !searchResults;
            price.setMinWidth(loading ? d(74) : 0);
            change.setMinWidth(loading ? d(48) : 0);
            String value=loading ? "" : book.price(s);
            boolean same=s.equals(price.getTag());
            prices.bind(loading,same,book.quote(s)!=null);
            if(!same) {
                price.animate().cancel();
                price.setAlpha(1);
                price.setTranslationY(0);
            }
            if (same && price.length()>0 && !price.getText().toString().equals(value)
                    && price.isAttachedToWindow() && !loading && ValueAnimator.areAnimatorsEnabled()) {
                price.setTranslationY(d(5));
                price.setAlpha(.35f);
                price.animate().translationY(0).alpha(1).setDuration(230).start();
            }
            price.setTag(s);
            price.setText(value);
            change.setText(loading ? "" : book.change(s,false));
            change.setTextColor(book.trend(s));
        }
    }

    private void detailPage(LinearLayout screen) {
        LinearLayout toolbar = line();
        inset(toolbar,12,10);
        add(toolbar,action("back","Back",this::back),46,46);
        gap(toolbar,10);
        add(toolbar,logo(selected),42,42);
        gap(toolbar,10);
        LinearLayout company = col();
        TextView name = label(book.name(selected),17,INK,700);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        add(company,name,FILL,AUTO);
        gap(company,3);
        add(company,single(label(book.identity(selected),12,MUTED,550)),FILL,AUTO);
        add(toolbar,company,0,AUTO);
        add(toolbar,heart(selected),48,48);
        add(screen,toolbar,FILL,AUTO);
        errorBar(screen);
        LinearLayout body = scroll(screen);
        details = col();
        inset(details,20,16);
        add(body,details,FILL,AUTO);
        chart = new ChartPanel(this,book,this::compareHistory);
        add(body,chart,FILL,AUTO);
        gap(body,12);
        LinearLayout rangePicker = line();
        inset(rangePicker,20,0);
        add(body,rangePicker,FILL,AUTO);
        String[] periods={"1D","1W","1M","3M","1Y"};
        Segments ranges=new Segments(this,periods,Arrays.asList(periods).indexOf(range),false,i->{
            if(range.equals(periods[i])) return;
            range=periods[i];
            requestChart(false);
        },true);
        add(rangePicker,ranges,FILL,AUTO);
        notes = label("",12,MUTED,450);
        inset(notes,20,12);
        add(body,notes,FILL,AUTO);
        stats = col();
        inset(stats,20,12);
        add(body,stats,FILL,AUTO);
        divider(screen);
        LinearLayout footer = col();
        inset(footer,20,12);
        add(footer,primary("bell","Set price alert",() -> createAlert(selected)),FILL,54);
        add(screen,footer,FILL,AUTO);
        drawDetails();
    }

    private void divider(LinearLayout screen) {
        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        screen.addView(divider,FILL,1);
    }

    private void drawDetails() {
        details.removeAllViews();
        String s = selected;
        LinearLayout values = line();
        add(values,single(label(book.price(s),38,INK,700)),0,AUTO);
        page.refreshIcon = new RefreshButton(this,"Refresh prices",this::manualRefresh);
        page.refreshIcon.loading(busy);
        add(values,page.refreshIcon,44,44);
        add(details,values,FILL,AUTO);
        boolean available = book.quote(s)!=null;
        String movement = available ? book.change(s,true)+"  ·  1 day" : busy ? "Loading quote…" : "Quote unavailable";
        add(details,label(movement,16,book.trend(s),650),FILL,AUTO);
        gap(details,7);
        TextView time = label((available ? when(book.asOf(s)) + "  ·  " : "") +
                (book.stale(s) || error!=null ? "Saved prices" : delay()),13,MUTED,500);
        time.setOnClickListener(v -> dataSheet());
        add(details,time,FILL,AUTO);
        stats.removeAllViews();
        add(stats,label("Session details",20,INK,700),FILL,AUTO);
        gap(stats,15);
        statPair("Open","open","Previous close","previousClose");
        gap(stats,17);
        statPair("High","high","Low","low");
        gap(stats,12);
        add(stats,ChartPanel.profile(this,book,s),FILL,AUTO);
        add(stats,explore.company(s),FILL,AUTO);
    }

    private void statPair(String left,String first,String right,String second) {
        LinearLayout pair = line();
        for (int i=0;i<2;i++) {
            LinearLayout info = col();
            add(info,label(i==0 ? left : right,13,MUTED,500),FILL,AUTO);
            gap(info,4);
            add(info,label(book.value(selected,i==0 ? first : second),16,INK,680),FILL,AUTO);
            add(pair,info,0,AUTO);
        }
        add(stats,pair,FILL,AUTO);
    }
}

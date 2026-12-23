package app.stocktracker.india;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.icu.text.NumberFormat;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

import static app.stocktracker.india.Ui.*;

final class ChartPanel extends LinearLayout {
    private static final int LINE_MODE = 0, BARS = 1, COMPARE = 2;
    private final StockBook book;
    private final BiConsumer<String,String> load;
    private final PriceChart graph;
    private final Segments modes;
    private final LinearLayout legend;
    private String symbol, range, other;
    private ChartSeries line, candles, comparison;
    private int mode;
    private boolean isIndex;
    private String error;
    private boolean waiting;
    private long peerSavedAt;

    ChartPanel(Context c, StockBook book, BiConsumer<String,String> load) {
        super(c);
        this.book = book;
        this.load = load;
        setOrientation(VERTICAL);
        LinearLayout strip=row(c);
        inset(strip,20,0);
        modes=new Segments(c,new String[]{"Line","Candles","Compare"},mode,false,next->{
            if(next==COMPARE) choosePeer();
            else if(next!=mode) { mode=next; showMode(); }
        });
        add(strip,modes,FILL,AUTO);
        add(this,strip,FILL,AUTO);
        gap(this,12);
        graph = new PriceChart(c);
        add(this,graph,FILL,235);
        legend = stack(c);
        inset(legend,20,0);
        add(this,legend,FILL,AUTO);
        setLoading();
    }

    void setLoading() {
        waiting = false;
        line = candles = comparison = null;
        error = null;
        legend.removeAllViews();
        drawModes();
        graph.setLoading();
    }

    void clear(String message) {
        setLoading();
        graph.clear(message);
    }

    void setSeries(String symbol, JSONArray points, String range, boolean isIndex, int lineColor) {
        this.symbol = symbol;
        this.range = range;
        this.isIndex = isIndex;
        line = ChartSeries.parse(points,false);
        candles = ChartSeries.parse(points,true);
        comparison = null;
        error = null;
        waiting = false;
        if (line.size() == 0) {
            clear(null);
            return;
        }
        showMode();
    }

    private void drawModes() {
        modes.select(mode);
        modes.available(line!=null);
    }

    private void showMode() {
        drawModes();
        legend.removeAllViews();
        if (line == null) return;
        if (mode == LINE_MODE) {
            graph.setSeries(line,range,isIndex,ACCENT);
        } else if (mode == BARS) {
            if (candles.size() == 0) {
                graph.clear("No complete candles for this period. Try 1M or use Line.");
                return;
            }
            graph.setSeries(candles,range,isIndex,ACCENT);
            hint("Touch a candle for open, high, low and close.");
        } else if (comparison == null) {
            if (error != null) { graph.clear(error); return; }
            graph.setLoading();
            hint("Loading " + other + "…");
            if (!waiting) {
                waiting = true;
                load.accept(other,range);
            }
        } else {
            graph.setSeries(comparison,range,true,ACCENT);
            LinearLayout key = row(getContext());
            int last = comparison.size()-1;
            marker(key,symbol,comparison.prices[last],ACCENT);
            gap(key,10);
            marker(key,other,comparison.peer[last],graph.comparisonColor());
            add(legend,key,FILL,AUTO);
            if(peerSavedAt>0) hint(other+" · "+Words.tr("Saved chart")+" · "+StockBook.when(peerSavedAt));
            hint("Price change from the first shared observation. Only matching dates are shown.");
        }
    }

    private void hint(String message) {
        gap(legend,6);
        add(legend,text(getContext(),message,12,MUTED,450),FILL,AUTO);
    }

    private void marker(LinearLayout parent, String name, double change, int color) {
        TextView label = text(getContext(),name + "   " + signed(change),13,color,700);
        label.setMaxLines(2);
        add(parent,label,0,AUTO);
    }

    boolean handleComparison(String requested, String interval, JSONObject result) {
        if (!waiting || !other.equals(requested) || !range.equals(interval)) return false;
        waiting = false;
        peerSavedAt=result.optBoolean("cached") ? result.optLong("savedAt") : 0;
        ChartSeries peer = ChartSeries.parse(result.optJSONArray("points"),false);
        ChartSeries shared = ChartSeries.compare(symbol,line,other,peer,"1D".equals(range));
        if (peer.size() == 0) error = "No price history for " + other + ". Choose another symbol.";
        else if (shared.size() == 0) error = "Too few shared observations. Try another period.";
        else comparison = shared;
        if (mode == COMPARE) showMode();
        return true;
    }

    private void choosePeer() {
        Context c = getContext();
        Dialog dialog = new Dialog(c);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        LinearLayout content = stack(c);
        inset(content,18,15);
        content.setBackground(bg(c,SURFACE,22));
        LinearLayout heading = row(c);
        add(heading,text(c,"Compare with",21,INK,700),0,AUTO);
        View close = icon(c,"close",MUTED,22);
        close.setContentDescription("Close");
        inset(close,12,12);
        tap(close,PAPER,24,dialog::dismiss);
        add(heading,close,46,46);
        add(content,heading,FILL,AUTO);
        gap(content,12);
        EditText search = new EditText(c);
        search.setTextColor(INK);
        search.setTextSize(16);
        search.setHintTextColor(MUTED);
        search.setHint("Search by name or symbol");
        search.setBackground(bg(c,PAPER,14));
        inset(search,14,0);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        add(content,search,FILL,50);
        gap(content,8);
        ListView matches = new ListView(c);
        matches.setDivider(new ColorDrawable(LINE));
        matches.setDividerHeight(1);
        class Choices extends BaseAdapter implements TextWatcher {
            List<String> values;
            String origin = symbol;
            void update(String query) {
                values = book.search(query, "gdf".equals(book.snapshot.optString("feedType")) || book.quote("SENSEX")!=null);
                values.remove(origin);
                notifyDataSetChanged();
                matches.setSelection(0);
            }
            void open(int row) {
                if (row < 0 || row>=getCount() || !isAttachedToWindow() || !origin.equals(symbol)) return;
                dialog.dismiss();
                mode = COMPARE;
                other = values.get(row);
                comparison = null;
                error = null;
                waiting = false;
                showMode();
            }
            @Override public int getCount() { return values==null ? 0 : values.size(); }
            @Override public String getItem(int position) { return values.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView label = recycled instanceof TextView ? (TextView)recycled : text(c,"",15,INK,600);
                String ticker = getItem(position);
                String company = book.name(ticker);
                label.setText(ticker.equals(company) ? ticker : company + "   ·   " + ticker);
                inset(label,6,14);
                label.setMinHeight(dp(c,54));
                label.setGravity(Gravity.CENTER_VERTICAL);
                return label;
            }
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { update(s.toString()); }
        }
        Choices choices = new Choices();
        TextView empty = text(c,"No matches",15,MUTED,550);
        empty.setGravity(Gravity.CENTER);
        add(content,empty,FILL,66);
        add(content,matches,FILL,0);
        matches.setEmptyView(empty);
        matches.setAdapter(choices);
        matches.setOnItemClickListener((p,v,i,id) -> choices.open(i));
        choices.update("");
        search.addTextChangedListener(choices);
        search.setOnEditorActionListener((v,action,event) -> {
            if (action!=EditorInfo.IME_ACTION_SEARCH) return false;
            choices.open(0);
            return true;
        });
        dialog.setContentView(content);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setGravity(Gravity.BOTTOM);
        window.setWindowAnimations(android.animation.ValueAnimator.areAnimatorsEnabled() ? R.style.SheetMotion : 0);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
        int height = Math.min(dp(c,480),Math.round(c.getResources().getDisplayMetrics().heightPixels*.80f));
        window.setLayout(Math.min(dp(c,660),c.getResources().getDisplayMetrics().widthPixels),height);
    }

    static View profile(Context c, StockBook book, String symbol) {
        LinearLayout body = stack(c);
        gap(body,13);
        boolean index = book.index(symbol);
        JSONObject info = book.info(symbol);
        String name = info==null ? book.name(symbol) : info.optString("name",book.name(symbol));
        String sector = info==null ? "" : info.optString("sector");
        add(body,text(c,index ? "Index profile" : "Company profile",19,INK,700),FILL,AUTO);
        gap(body,10);
        add(body,text(c,name,16,INK,650),FILL,AUTO);
        gap(body,4);
        String identity = book.identity(symbol);
        if (!index && !sector.isEmpty()) identity += "  ·  " + sector;
        add(body,text(c,identity,13,MUTED,500),FILL,AUTO);
        double high = book.field(symbol,"fiftyTwoWeekHigh"), low = book.field(symbol,"fiftyTwoWeekLow");
        if (high>=low && low>0) {
            profileRow(body,"52-week high",book.value(symbol,"fiftyTwoWeekHigh"));
            profileRow(body,"52-week low",book.value(symbol,"fiftyTwoWeekLow"));
        }
        double change = book.field(symbol,"perChange30d");
        double volume = book.field(symbol,"volume");
        if (Double.isFinite(change)) profileRow(body,"30-day change",signed(change));
        if (Double.isFinite(volume) && volume>=0) profileRow(body,"Volume",
                NumberFormat.getIntegerInstance(StockBook.INDIA).format(volume));
        gap(body,12);
        return body;
    }

    private static void profileRow(LinearLayout body, String title, String value) {
        Context c = body.getContext();
        gap(body,13);
        LinearLayout pair = row(c);
        add(pair,text(c,title,14,MUTED,500),0,AUTO);
        add(pair,text(c,value,15,INK,650),AUTO,AUTO);
        add(body,pair,FILL,AUTO);
    }

    private static String signed(double value) {
        return String.format(Locale.ENGLISH,value > 0 ? "+%.2f%%" : "%.2f%%",value);
    }
}

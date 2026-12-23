package app.stocktracker.india;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;
import static app.stocktracker.india.Ui.*;
import static app.stocktracker.india.StockBook.*;

final class Explore {
    private static final String NSE="https://www.nse.in/";
    private final Activity a;
    private final StockBook book;
    private final Consumer<String> open;
    private final Runnable settings;
    private LinearLayout content;
    private int section;
    private boolean saved;
    private Segments sections;
    private static final class FeedRows {
        final JSONArray rows;
        final long expires;
        FeedRows(JSONArray rows,long ttl) {
            this.rows=rows;
            expires=android.os.SystemClock.elapsedRealtime()+ttl;
        }
    }
    private final android.util.LruCache<String,FeedRows> cache=new android.util.LruCache<>(40);
    private final Map<String,LinearLayout> running=new HashMap<>();

    Explore(Activity activity, StockBook book, Consumer<String> open, Runnable settings) {
        a=activity; this.book=book; this.open=open; this.settings=settings;
    }

    void detach() { content=null; sections=null; }

    void render(LinearLayout body) {
        inset(body,20,4);
        sections=new Segments(a,new String[]{"Heatmap","News","Calendar"},section,false,slot->{
            if(section==slot) return;
            section=slot;
            sections.select(slot);
            refresh();
            enter(content,8);
        });
        add(body,sections,FILL,AUTO);
        content=stack(a);
        add(body,content,FILL,AUTO);
        refresh();
    }

    private void heading(LinearLayout body,String title) {
        gap(body,20);
        add(body,text(a,title,20,INK,720),FILL,AUTO);
        gap(body,10);
    }

    private void note(LinearLayout body,String message) {
        add(body,text(a,message,13,MUTED,480),FILL,AUTO);
        gap(body,10);
    }

    void refresh() {
        if(content==null) return;
        content.removeAllViews();
        if(section==0) heatmap();
        else if(section==1) news();
        else calendar();
        gap(content,22);
    }

    private void heatmap() {
        LinearLayout top=row(a);
        gap(content,20);
        add(top,text(a,"Sector view",20,INK,700),0,AUTO);
        TextView toggle=single(text(a,saved ? "Watchlist" : "Featured",14,ACCENT,650));
        inset(toggle,12,9);
        tap(toggle,LIGHT,14,()->{ saved=!saved; refresh(); enter(content,6); });
        add(top,toggle,AUTO,AUTO);
        add(content,top,FILL,AUTO);
        gap(content,7);
        List<String> source=saved ? new ArrayList<>(book.saved) : Arrays.asList(FEATURED);
        List<String> stocks=new ArrayList<>();
        int up=0,down=0;
        for(String s : source) {
            double delta=book.field(s,"changePercent");
            if(book.index(s) || book.stale(s) || !Double.isFinite(delta)) continue;
            stocks.add(s);
            if(delta>0) up++;
            if(delta<0) down++;
        }
        book.sortChanges(stocks,false);
        note(content,(saved ? book.active : "Featured stocks")+"   ·   "+up+" up   ·   "+down+" down");
        if(stocks.isEmpty()) { note(content,"Waiting for stock prices in this list."); return; }
        LinearLayout balance=row(a);
        int flat=stocks.size()-up-down;
        for(int value : new int[]{0,1,2}) {
            int count=value==0 ? up : value==1 ? flat : down;
            if(count==0) continue;
            View slice=new View(a);
            slice.setBackgroundColor(value==0 ? UP : value==1 ? MUTED : DOWN);
            balance.addView(slice,new LinearLayout.LayoutParams(0,dp(a,6),count));
        }
        balance.setBackground(bg(a,LINE,6));
        balance.setClipToOutline(true);
        add(content,balance,FILL,6);
        gap(content,16);
        for(int i=0;i<stocks.size();i+=2) {
            LinearLayout pair=row(a);
            if(i>0) gap(content,8);
            for(int j=0; j<2; j++) {
                if(j==1) gap(pair,8);
                if(i+j>=stocks.size()) { add(pair,new Space(a),0,1); break; }
                String symbol=stocks.get(i+j);
                double value=book.field(symbol,"changePercent");
                // Neutral at zero, with stronger shading for larger moves.
                int tint=value>0 ? UP : value<0 ? DOWN : MUTED;
                int color=value==0 ? PAPER : alpha(tint,22+(int)Math.min(35,Math.abs(value)*13));
                LinearLayout tile=stack(a);
                inset(tile,16,16);
                add(tile,single(text(a,symbol,14,INK,650)),FILL,AUTO);
                gap(tile,3);
                add(tile,text(a,book.change(symbol,false),23,tint,700),FILL,AUTO);
                gap(tile,5);
                JSONObject details=book.info(symbol);
                String sector=details==null ? book.name(symbol) : details.optString("sector",book.name(symbol));
                add(tile,single(text(a,sector,12,INK,500)),FILL,AUTO);
                tap(tile,color,16,()->open.accept(symbol));
                add(pair,tile,0,AUTO);
            }
            add(content,pair,FILL,AUTO);
        }
        gap(content,14);
        note(content,"Daily change from the previous close. Stronger shading shows larger changes. Only stocks with quotes are included.");
    }

    private void link(LinearLayout parent,String title,String detail,String symbol,Runnable go) {
        LinearLayout row=row(a);
        inset(row,0,13);
        ImageView icon=icon(a,symbol,ACCENT,23);
        inset(icon,9,9);
        icon.setBackground(bg(a,LIGHT,13));
        add(row,icon,42,42);
        gap(row,12);
        LinearLayout info=stack(a);
        add(info,text(a,title,15,INK,670),FILL,AUTO);
        gap(info,5);
        add(info,text(a,detail,12,MUTED,500),FILL,AUTO);
        add(row,info,0,AUTO);
        gap(row,6);
        if(go!=null) {
            add(row,icon(a,"arrow",MUTED,19),19,19);
            tap(row,0,12,go);
        }
        add(parent,row,FILL,AUTO);
        View line=new View(a);
        line.setBackgroundColor(LINE);
        parent.addView(line,FILL,1);
    }

    private void external(String url) {
        if(!Server.valid(url.split("[?#]",2)[0])) return;
        try { a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch(ActivityNotFoundException e) { Toast.makeText(a,"No browser available",Toast.LENGTH_SHORT).show(); }
    }

    private void feed(LinearLayout box,String route) {
        String base=Server.base(a);
        String key=base+"/"+route;
        if(base.isEmpty()) {
            link(box,"Connect a news and events feed","Requires a licensed TickerNest server","sliders",settings);
            return;
        }
        FeedRows entrySet=cache.get(key);
        if(entrySet!=null && entrySet.expires>android.os.SystemClock.elapsedRealtime()) {
            JSONArray rows=entrySet.rows;
            if(rows==null) { note(box,"Feed unavailable"); return; }
            if(rows.length()==0) note(box,"No entries available from this provider.");
            for(int i=0;i<Math.min(40,rows.length());i++) {
                JSONObject entry=rows.optJSONObject(i);
                if(entry==null || entry.optString("title").trim().isEmpty()) continue;
                String url=entry.optString("url");
                String source=entry.optString("source");
                String ticker=entry.optString("symbol");
                link(box,entry.optString("title"),(ticker.isEmpty() ? "" : ticker+"   ·   ")+source+
                        "   ·   "+when(entry.optLong("time")),route.startsWith("news") ? "news":"calendar",
                        url.startsWith("https://") ? ()->external(url) : null);
            }
            return;
        }
        note(box,"Updating…");
        // Price refreshes may replace a detail panel while its news is loading.
        // Reuse the request and deliver to the newest panel for this route.
        if(running.put(key,box)!=null) return;
        Server.pool.execute(()->{
            JSONArray response;
            try { response=new JSONArray(Server.get(a,route)); }
            catch(Exception e) { response=null; }
            JSONArray rows=response;
            a.runOnUiThread(()->{
                LinearLayout target=running.remove(key);
                if(a.isDestroyed() || !base.equals(Server.base(a))) return;
                long ttl=rows==null ? 15000L : route.startsWith("events") ? 900000L : 120000L;
                cache.put(key,new FeedRows(rows,ttl));
                if(target!=null && target.isAttachedToWindow()) { target.removeAllViews(); feed(target,route); }
            });
        });
    }

    private void panel(LinearLayout parent,String route) {
        LinearLayout box=stack(a);
        add(parent,box,FILL,AUTO);
        feed(box,route);
    }

    private void news() {
        heading(content,"Market news");
        panel(content,"news");
        link(content,"Company announcements","NSE India  ·  Opens in browser","news",()->external(NSE+"companies-listing/corporate-filings-announcements"));
        heading(content,"Session recap");
        note(content,"From featured stock prices  ·  "+when(book.snapshot.optLong("asOf")));
        for(String symbol:FEATURED) {
            if(book.stale(symbol) || !Double.isFinite(book.field(symbol,"changePercent"))) continue;
            link(content,book.name(symbol)+"   "+book.change(symbol,false),
                book.price(symbol)+"  ·  Previous close "+book.value(symbol,"previousClose"),
                "trend",()->open.accept(symbol));
        }
    }

    View company(String symbol) {
        LinearLayout box=stack(a);
        if(!book.index(symbol)) {
            heading(box,"Company news");
            if(!Server.base(a).isEmpty()) {
                panel(box,"news?symbol="+Uri.encode(symbol));
                panel(box,"events?symbol="+Uri.encode(symbol));
            }
            link(box,"Announcements and filings","NSE India  ·  "+symbol,"news",
                    ()->external(NSE+"companies-listing/corporate-filings-announcements?symbol="+Uri.encode(symbol)));
        }
        return box;
    }

    private void calendar() {
        heading(content,"Market calendar");
        panel(content,"events");
        link(content,"Earnings and results","NSE India  ·  Opens in browser","calendar",()->external(NSE+"companies-listing/corporate-filings-financial-results"));
        link(content,"Dividends and corporate actions","NSE India  ·  Opens in browser","layers",()->external(NSE+"companies-listing/corporate-filings-actions"));
        heading(content,"Exchange holidays");
        link(content,"Check the exchange calendar","NSE India  ·  Latest changes","calendar",
                ()->external(NSE+"resources/exchange-communication-holidays"));
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Kolkata"));
        // Hosted calendars come from the publisher. Never present the old
        // prototype schedule as the current exchange calendar.
        if(today.getYear()!=2026 || !Server.base(a).isEmpty()) return;
        String[] dates={"01-26 Republic Day","03-03 Holi","03-26 Ram Navami","03-31 Mahavir Jayanti","04-03 Good Friday","04-14 Ambedkar Jayanti","05-01 Maharashtra Day","05-28 Bakri Id","06-26 Muharram","09-14 Ganesh Chaturthi","10-02 Gandhi Jayanti","10-20 Dussehra","11-10 Diwali","11-24 Guru Nanak Jayanti","12-25 Christmas"};
        DateTimeFormatter stamp=DateTimeFormatter.ofPattern("EEE, d MMM yyyy",Locale.ENGLISH);
        for(String event:dates) {
            LocalDate date=LocalDate.parse("2026-"+event.substring(0,5));
            if(!date.isBefore(today)) link(content,event.substring(6),stamp.format(date)+"  ·  NSE equities","calendar",null);
        }
        gap(content,13);
        note(content,"Scheduled 2026 holidays from NSE circular CMTR/71775. Check the exchange for changes and later dates.");
    }
}

package app.stocktracker.india;

import android.content.Context;
import android.content.SharedPreferences;
import android.icu.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

final class StockBook {
    static final String[] FEATURED = {"RELIANCE","TMPV","INFY","HDFCBANK","TCS","ICICIBANK","SBIN","BHARTIARTL","ITC","LT"};
    static final Locale INDIA = new Locale("en","IN");
    private Directory catalog=new Directory();
    private final SharedPreferences prefs;
    private final Context app;
    final LinkedHashMap<String,JSONArray> lists = new LinkedHashMap<>();
    String active;
    private final NumberFormat money = NumberFormat.getNumberInstance(INDIA);
    final LinkedHashSet<String> saved = new LinkedHashSet<>();
    JSONObject snapshot = new JSONObject(), quotes = new JSONObject();

    StockBook(Context context) {
        app = context.getApplicationContext();
        money.setMinimumFractionDigits(2);
        money.setMaximumFractionDigits(2);
        prefs = context.getSharedPreferences("native_state", Context.MODE_PRIVATE);
        active=prefs.getString("active_list","Favourites");
        try {
            JSONObject savedLists=new JSONObject(prefs.getString("lists","{}"));
            for(Iterator<String> it=savedLists.keys();it.hasNext();) {
                String key=it.next();
                lists.put(key,savedLists.getJSONArray(key));
            }
        } catch(JSONException ignored) {}
        if(!lists.containsKey(active)) lists.put(active,new JSONArray());
        if (prefs.contains("watchlist")) {
            try {
                readSaved(new JSONArray(prefs.getString("watchlist","[]")));
                lists.put(active,new JSONArray(saved));
                return;
            } catch (JSONException ignored) {}
        }
        saved.addAll(Arrays.asList(FEATURED).subList(0,4));
    }

    private void readSaved(JSONArray list) {
        saved.clear();
        for (int n=0; n<list.length(); n++) {
            String value = list.optString(n);
            if (value.matches("[A-Z0-9&.-]{1,20}")) saved.add(value);
        }
    }

    void migrate(JSONArray old) {
        if (prefs.contains("watchlist")) {
            if (!prefs.contains("lists")) save();
            return;
        }
        if (old != null) readSaved(old);
        save();
    }

    void save() {
        lists.put(active,new JSONArray(saved));
        prefs.edit().putString("watchlist",lists.get(active).toString())
                .putString("active_list",active).putString("lists",new JSONObject(lists).toString()).apply();
        MarketWidget.watch(app,saved);
    }

    void select(String name) {
        active=name;
        readSaved(lists.containsKey(name) ? lists.get(name) : new JSONArray());
        save();
    }

    void rename(String name) {
        lists.remove(active);
        active=name;
        save();
    }

    void deleteActive() {
        if(lists.size()<2) return;
        lists.remove(active);
        select(lists.keySet().iterator().next());
    }

    void move(String symbol, int position) {
        if (!saved.remove(symbol)) return;
        ArrayList<String> order=new ArrayList<>(saved);
        order.add(Math.max(0,Math.min(position,order.size())),symbol);
        saved.clear();
        saved.addAll(order);
        save();
    }

    String backup() {
        return new JSONObject(lists).toString();
    }

    int merge(String json) throws JSONException {
        JSONObject incoming = new JSONObject(json);
        if(incoming.length()==0 || incoming.length()>100) throw new JSONException("Watchlists");
        Map<String,JSONArray> checked = new LinkedHashMap<>();
        int total=0;
        for(Iterator<String> it=incoming.keys();it.hasNext();) {
            String key=it.next();
            if(key.trim().isEmpty() || key.length()>40 || key.matches(".*[\\p{Cntrl}].*"))
                throw new JSONException("Name");
            JSONArray list=incoming.getJSONArray(key);
            total+=list.length();
            if(total>2500) throw new JSONException("Oversized file");
            LinkedHashSet<String> values=new LinkedHashSet<>();
            JSONArray existing=lists.get(key);
            if(existing!=null) for(int i=0;i<existing.length();i++) values.add(existing.getString(i));
            for(int i=0;i<list.length();i++) {
                String s=list.getString(i);
                if(!s.matches("[A-Z0-9&.-]{1,20}")) throw new JSONException("Bad symbol");
                values.add(s);
            }
            checked.put(key,new JSONArray(values));
        }
        lists.putAll(checked);
        select(active);
        return checked.size();
    }

    private static final class Listing {
        final JSONObject info;
        final String symbol, name, aliases, display;
        final int position;
        final boolean index, featured, publicOnly;

        Listing(String symbol, JSONObject info, int position) {
            this.symbol=symbol;
            this.info=info;
            this.position=position;
            String full=info.optString("name",symbol);
            name=full.toUpperCase(Locale.ROOT);
            aliases=info.optString("aliases").toUpperCase(Locale.ROOT);
            int end=full.length()-8;
            display=info.optString("shortName",full.regionMatches(true,end," Limited",0,8) ? full.substring(0,end) : full);
            index=info.optBoolean("isIndex");
            featured=info.optBoolean("featured");
            publicOnly=info.optBoolean("publicOnly");
        }
    }

    // Build large directories in isolation, then publish the complete snapshot on the UI thread.
    static final class Directory {
        private final Map<String,Listing> listings = new HashMap<>();
        private final List<Listing> directoryOrder = new ArrayList<>();
        private final Map<Integer,BitSet> searchIndex = new HashMap<>();
        private String lastQuery;
        private boolean lastPaid;
        private List<String> lastResults;

        // Each bit is a stable directory position. Single characters cover the first
        // keystroke, adjacent character pairs narrow substring and alias searches.
        private void indexText(String text, int position, boolean add) {
            for(int i=0;i<text.length();i++) {
                int ch=text.charAt(i);
                searchIndex.computeIfAbsent(ch,k->new BitSet()).set(position,add);
                if(i>0) {
                    int pair=(text.charAt(i-1)<<16) | ch;
                    searchIndex.computeIfAbsent(pair,k->new BitSet()).set(position,add);
                }
            }
        }

        private void indexListing(Listing item,boolean add) {
            indexText(item.symbol,item.position,add);
            indexText(item.name,item.position,add);
            indexText(item.aliases,item.position,add);
        }

        private void putListing(String symbol,JSONObject info) {
            Listing old=listings.get(symbol);
            Listing item=new Listing(symbol,info,old==null ? directoryOrder.size() : old.position);
            if(old==null) directoryOrder.add(item);
            else {
                indexListing(old,false);
                directoryOrder.set(old.position,item);
            }
            listings.put(symbol,item);
            indexListing(item,true);
            lastQuery=null;
            lastResults=null;
        }

        private void add(JSONArray entries) {
            for (int i=0; i<entries.length(); i++) {
                JSONObject item = entries.optJSONObject(i);
                if (item != null) putListing(item.optString("symbol"),item);
            }
        }

        private BitSet candidates(String key) {
            BitSet matches=new BitSet();
            if(key.isEmpty()) matches.set(0,directoryOrder.size());
            else if(key.length()==1) {
                BitSet first=searchIndex.get((int)key.charAt(0));
                if(first!=null) matches.or(first);
            } else {
                for(int i=1;i<key.length();i++) {
                    BitSet pair=searchIndex.get((key.charAt(i-1)<<16) | key.charAt(i));
                    if(pair==null) return new BitSet();
                    if(i==1) matches.or(pair);
                    else matches.and(pair);
                    if(matches.isEmpty()) break;
                }
            }
            return matches;
        }

        List<String> search(String query, boolean paid) {
            String key = query.trim().toUpperCase(Locale.ROOT);
            // The comparison picker removes its current symbol from the returned list.
            if(key.equals(lastQuery) && paid==lastPaid) return new ArrayList<>(lastResults);
            BitSet matches=candidates(key);
            List<String> starts = new ArrayList<>(), more = new ArrayList<>();
            for(int i=matches.nextSetBit(0); i>=0; i=matches.nextSetBit(i+1)) {
                Listing item=directoryOrder.get(i);
                String symbol=item.symbol;
                if (item.index && (paid ? item.publicOnly : "SENSEX".equals(symbol))) continue;
                if (key.isEmpty()) {
                    if (item.featured) starts.add(symbol);
                    else more.add(symbol);
                    continue;
                }
                // Pairs can occur out of order or in different fields. Check actual text.
                if (symbol.equals(key)) starts.add(0,symbol);
                else if (symbol.startsWith(key) || item.name.startsWith(key)) starts.add(symbol);
                else if (item.name.contains(key) || symbol.contains(key) || item.aliases.contains(key)) more.add(symbol);
            }
            starts.addAll(more);
            lastQuery=key;
            lastPaid=paid;
            lastResults=new ArrayList<>(starts);
            return starts;
        }
    }

    static Directory buildDirectory(JSONArray entries) {
        Directory result=new Directory();
        result.add(entries);
        return result;
    }

    void replaceDirectory(Directory directory) { catalog=directory; }
    void directory(JSONArray entries) { catalog.add(entries); }
    List<String> search(String query,boolean paid) { return catalog.search(query,paid); }

    boolean hasDirectory() { return catalog.listings.size() > 14; }
    JSONObject info(String s) {
        Listing item=catalog.listings.get(s);
        return item==null ? null : item.info;
    }

    void seedFromCache() {
        for(Iterator<String> keys=quotes.keys(); keys.hasNext();) {
            String symbol=keys.next();
            JSONObject quote=quotes.optJSONObject(symbol);
            if(quote==null) continue;
            try {
                catalog.putListing(symbol,new JSONObject().put("name",quote.optString("name",symbol))
                        .put("exchange","SENSEX".equals(symbol) ? "BSE" : "NSE")
                        .put("isIndex",symbol.matches("NIFTY|SENSEX|BANKNIFTY|NIFTYIT"))
                        .put("featured",true));
            } catch(JSONException invalid) { /* Ignore invalid cached entries. */ }
        }
    }

    boolean stale(String symbol) {
        JSONObject value=quote(symbol);
        return value!=null && (value.optBoolean("lastKnown") || value.optBoolean("cached") || value.optBoolean("stale"));
    }

    enum Order {
        CUSTOM("Custom order","Custom"), NAME("Name A–Z","Name A–Z"),
        RISE("Day change · highest first","Day % ↓"), FALL("Day change · lowest first","Day % ↑"),
        PRICE("Price · highest first","Price ↓"), LOW_PRICE("Price · lowest first","Price ↑");
        final String title, shortTitle;
        Order(String title,String shortTitle) { this.title=title; this.shortTitle=shortTitle; }
    }

    int direction(String s) {
        double change=field(s,"changePercent");
        if(stale(s) || !Double.isFinite(change)) return 0;
        return change>0 ? 1 : change<0 ? -1 : 0;
    }

    // Sort a copy. Ties keep the custom order used by the widget and by list backups.
    List<String> watchRows(Order order,int direction) {
        List<String> rows=new ArrayList<>();
        for(String s:saved) if(direction==0 || direction(s)==direction) rows.add(s);
        if(order==Order.NAME) rows.sort((a,b)->name(a).compareToIgnoreCase(name(b)));
        else if(order!=Order.CUSTOM) sortValues(rows,order,true);
        return rows;
    }

    void sortChanges(List<String> rows,boolean ascending) {
        sortValues(rows,ascending ? Order.FALL : Order.RISE,false);
    }

    private static final class SortValue {
        final String symbol;
        final double value;
        final int group;

        SortValue(String symbol,double value,int group) {
            this.symbol=symbol;
            this.value=value;
            this.group=group;
        }
    }

    private void sortValues(List<String> rows,Order order,boolean staleLast) {
        if(rows.size()<2) return;
        boolean prices=order==Order.PRICE || order==Order.LOW_PRICE;
        boolean ascending=order==Order.FALL || order==Order.LOW_PRICE;
        String metric=prices ? "price" : "changePercent";
        // Extract numeric keys once per row. Never reuse them across quote updates.
        List<SortValue> keys=new ArrayList<>(rows.size());
        for(String symbol:rows) {
            double value=field(symbol,metric);
            boolean skip=staleLast && (stale(symbol) || !Double.isFinite(value));
            // Equities, then index points, then missing/old quotes in saved order.
            int group=skip ? 2 : prices && index(symbol) ? 1 : 0;
            keys.add(new SortValue(symbol,skip ? Double.NaN : value,group));
        }
        keys.sort((a,b)->{
            if(a.group!=b.group) return Integer.compare(a.group,b.group);
            return ascending ? Double.compare(a.value,b.value) : Double.compare(b.value,a.value);
        });
        for(int i=0;i<keys.size();i++) rows.set(i,keys.get(i).symbol);
    }

    void update(JSONObject data,String selected) {
        JSONObject fresh=data.optJSONObject("quotes");
        Set<String> keep=new LinkedHashSet<>(saved);
        Collections.addAll(keep,FEATURED);
        Collections.addAll(keep,"NIFTY","SENSEX","BANKNIFTY","NIFTYIT");
        if(selected!=null) keep.add(selected);
        try {
            JSONObject visible=new JSONObject();
            for(Iterator<String> keys=fresh.keys();keys.hasNext();) {
                String s=keys.next();
                visible.put(s,fresh.get(s));
            }
            for(String s:keep) {
                JSONObject old=quote(s);
                if(old!=null && !fresh.has(s)) {
                    visible.put(s,new JSONObject(old.toString()).put("lastKnown",true));
                }
            }
            data.put("quotes",visible);
        } catch(JSONException invalid) { /* Keep the unmodified snapshot. */ }
        snapshot=data;
        quotes=data.optJSONObject("quotes");
    }


    JSONObject quote(String s) { return quotes.optJSONObject(s); }
    double field(String s, String key) {
        JSONObject q = quote(s);
        return q == null ? Double.NaN : q.optDouble(key, Double.NaN);
    }

    long asOf(String s) {
        JSONObject q = quote(s);
        return q == null ? 0 : q.optLong("asOf");
    }

    boolean index(String s) {
        Listing item=catalog.listings.get(s);
        return item!=null ? item.index : "NIFTY".equals(s) || "SENSEX".equals(s)
                || "BANKNIFTY".equals(s) || "NIFTYIT".equals(s);
    }

    String name(String s) {
        Listing item=catalog.listings.get(s);
        if(item!=null) return item.display;
        JSONObject row=quote(s);
        if(row!=null && !row.optString("name").isEmpty()) return row.optString("name");
        // The fixed build has no embedded JS catalog. Keep the ten default
        // labels legible during first load and when the directory is unavailable.
        switch(s) {
            case "RELIANCE": return "Reliance Industries";
            case "TMPV": return "Tata Motors Passenger Vehicles";
            case "INFY": return "Infosys";
            case "HDFCBANK": return "HDFC Bank";
            case "TCS": return "Tata Consultancy Services";
            case "ICICIBANK": return "ICICI Bank";
            case "SBIN": return "State Bank of India";
            case "BHARTIARTL": return "Bharti Airtel";
            case "LT": return "Larsen & Toubro";
            case "NIFTY": return "NIFTY 50";
            case "BANKNIFTY": return "NIFTY BANK";
            case "NIFTYIT": return "NIFTY IT";
            default: return s;
        }
    }

    String identity(String s) {
        JSONObject info = info(s);
        String exchange = info == null ? "NSE" : info.optString("exchange","NSE");
        return exchange + "  ·  " + (index(s) ? "Index" : s);
    }

    String price(String s) { return value(s,"price"); }

    String value(String s, String k) {
        double price = field(s,k);
        return Double.isFinite(price) ? (index(s) ? "" : "₹") + money.format(price) : "—";
    }

    String change(String s, boolean full) {
        double percent = field(s,"changePercent");
        if (!Double.isFinite(percent)) return "—";
        String change = (percent > 0 ? "+" : "") + String.format(Locale.US,"%.2f%%",percent);
        if (!full) return change;
        double amount = field(s,"change");
        return (amount > 0 ? "+" : "") + money.format(amount) + "  (" + change + ")";
    }

    int trend(String s) {
        double percent = field(s,"changePercent");
        return percent > 0 ? Ui.UP : percent < 0 ? Ui.DOWN : Ui.MUTED;
    }

    static String when(long time) {
        if (time <= 0) return "Time unavailable";
        SimpleDateFormat format = new SimpleDateFormat("d MMM, h:mm a 'IST'", INDIA);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return format.format(new Date(time));
    }
}

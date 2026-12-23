package app.stocktracker.india;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Phone-only adapter for periodic checks. Reuses the foreground transport without starting a WebView. */
final class DeviceQuotes {
    private static final String VERSION = "2025-03-26";
    private static final DateTimeFormatter[] STAMPS = {
        new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("uuuu-MM-dd HH:mm[:ss]").toFormatter(Locale.ENGLISH),
        new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d-MMM-uuuu HH:mm[:ss]").toFormatter(Locale.ENGLISH)
    };
    private static final ZoneId IST=ZoneId.of("Asia/Kolkata");
    private static final Map<String,String> INDEX = new HashMap<>();
    static {
        INDEX.put("NIFTY 50","NIFTY");
        INDEX.put("NIFTY BANK","BANKNIFTY");
        INDEX.put("NIFTY IT","NIFTYIT");
    }
    private final Map<String,String> headers = new HashMap<>();
    private final JSONObject quotes = new JSONObject();
    private int requestId;
    private long latest;

    static JSONObject load(List<String> symbols) throws IOException, JSONException {
        return new DeviceQuotes().read(symbols);
    }

    private JSONObject read(List<String> symbols) throws IOException, JSONException {
        JSONObject init = new JSONObject().put("protocolVersion",VERSION).put("capabilities",new JSONObject())
                .put("clientInfo",new JSONObject().put("name","Stock Tracker").put("version","4.4.0"));
        if (!VERSION.equals(request("initialize",init).optString("protocolVersion"))) {
            throw new IOException("Protocol not supported");
        }
        headers.put("MCP-Protocol-Version",VERSION);
        request("notifications/initialized",null);
        return collect(symbols,this::call);
    }

    interface Reader {
        JSONObject get(String name,JSONObject args) throws IOException,JSONException;
    }

    private static void checkRunning() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
    }

    JSONObject collect(List<String> symbols,Reader reader) throws IOException,JSONException {
        Map<String,Set<String>> buckets=new LinkedHashMap<>();
        Set<String> requested=new LinkedHashSet<>(symbols);
        for(String symbol:requested) {
            if(symbol==null || "SENSEX".equals(symbol) || INDEX.containsValue(symbol)
                    || !symbol.matches("[A-Z0-9&.-]{1,20}")) continue;
            buckets.computeIfAbsent(symbol.substring(0,1),prefix->new LinkedHashSet<>()).add(symbol);
        }
        if(requested.contains("NIFTY") || requested.contains("BANKNIFTY"))
            indices(reader,"derivatives","NIFTY",requested);
        if(requested.contains("NIFTYIT")) indices(reader,"sectoral","NIFTY IT",requested);

        // NSE supports prefix groups, capped at 500. Do not send unrequested
        // rows to the widget or alerts. Fetch missing members individually.
        for(Map.Entry<String,Set<String>> group:buckets.entrySet()) {
            checkRunning();
            if(group.getValue().size()>1 && group.getKey().matches("[A-Z0-9]")) {
                try {
                    JSONArray stocks=reader.get("cm_get_equity_stocks",new JSONObject()
                            .put("symbolFilter",group.getKey()).put("limit",500)).getJSONArray("stocks");
                    for(int i=0;i<stocks.length();i++) {
                        JSONObject stock=stocks.optJSONObject(i);
                        if(stock==null || !"EQ".equals(stock.optString("series"))) continue;
                        String symbol=stock.optString("symbol");
                        if(group.getValue().contains(symbol)) {
                            put(symbol,stock,false,stamp(stock.optString("latestTimestamp")));
                        }
                    }
                } catch(IOException | JSONException unsupported) { /* Single-symbol fallback below. */ }
            }
            for(String symbol:group.getValue()) {
                if(quotes.has(symbol)) continue;
                checkRunning();
                try {
                    JSONObject stock=reader.get("cm_get_stock_quote",new JSONObject().put("symbol",symbol)).optJSONObject("stock");
                    if(stock!=null && symbol.equals(stock.optString("symbol")) && "EQ".equals(stock.optString("series","EQ")))
                        put(symbol,stock,false,stamp(stock.optString("latestTimestamp")));
                } catch (JSONException invalid) { /* Keep other valid rows. */ }
            }
        }
        if (quotes.length()==0) return null;
        return new JSONObject().put("mode","live").put("feedType","public").put("provider","NSE India")
                .put("asOf",latest).put("status","unknown").put("delayLabel","1–3 min delay").put("quotes",quotes);
    }

    private void indices(Reader reader,String group,String filter,Set<String> symbols) throws IOException {
        checkRunning();
        try {
            JSONObject data=reader.get("cm_get_live_indices",new JSONObject().put("group",group).put("nameFilter",filter));
            readIndices(data,symbols);
        } catch(JSONException invalid) { /* Other groups can still be usable. */ }
    }

    private void readIndices(JSONObject data,Set<String> symbols) throws JSONException {
        JSONObject groups=data.getJSONObject("indices");
        long time=stamp(data.optString("nseTimestamp"));
        for (java.util.Iterator<String> names=groups.keys();names.hasNext();) {
            String name=names.next();
            JSONArray values=groups.optJSONArray(name);
            if (values==null) continue;
            for (int i=0;i<values.length();i++) {
                JSONObject value=values.optJSONObject(i);
                if (value==null) continue;
                String symbol=INDEX.get(value.optString("indexName").toUpperCase(Locale.ROOT));
                if (symbol!=null && symbols.contains(symbol)) {
                    put(symbol,value,true,time>0 ? time : stamp(value.optString("timeVal")));
                }
            }
        }
    }

    private void put(String symbol,JSONObject row,boolean index,long time) throws JSONException {
        double price=row.optDouble(index ? "last" : "lastTradedPrice");
        if (time<=0 || !Double.isFinite(price) || price<=0) return;
        JSONObject quote = new JSONObject().put("symbol",symbol).put("price",price).put("asOf",time);
        double previous=row.optDouble(index ? "previousClose" : "preClosePrice");
        if (Double.isFinite(previous) && previous>0) {
            double change=Math.round((price-previous)*100)/100.0;
            quote.put("previousClose",previous).put("change",change).put("changePercent",change*100/previous);
        }
        for (String item : new String[]{"open","high","low"}) {
            double amount=row.optDouble(index ? item : item+"Price");
            if (Double.isFinite(amount) && amount>0) quote.put(item,amount);
        }
        quotes.put(symbol,quote);
        latest=Math.max(time,latest);
    }

    static long stamp(String value) {
        String input=value.trim();
        if (input.length()>10 && input.charAt(10)=='T') input=input.substring(0,10)+" "+input.substring(11);
        for (DateTimeFormatter parser : STAMPS) {
            try {
                return LocalDateTime.parse(input,parser).atZone(IST).toInstant().toEpochMilli();
            } catch (DateTimeParseException ignored) {}
        }
        return 0;
    }

    private JSONObject call(String name,JSONObject args) throws IOException, JSONException {
        JSONObject result=request("tools/call",new JSONObject().put("name",name).put("arguments",args));
        if (result.optBoolean("isError")) throw new JSONException("Quote unavailable");
        JSONObject payload=result.optJSONObject("structuredContent");
        if (payload!=null) return payload;
        JSONArray content=result.getJSONArray("content");
        for (int i=0;i<content.length();i++) {
            JSONObject item=content.getJSONObject(i);
            if ("text".equals(item.optString("type"))) return new JSONObject(item.getString("text"));
        }
        throw new JSONException("No quote");
    }

    private JSONObject request(String method,JSONObject params) throws IOException, JSONException {
        int id=++requestId;
        JSONObject request=new JSONObject().put("jsonrpc","2.0").put("method",method);
        if (params!=null) request.put("id",id).put("params",params);
        String body=Base64.getEncoder().encodeToString(request.toString().getBytes(StandardCharsets.UTF_8));
        headers.put("X-Tracker-Body",body);
        NseTransport result=NseTransport.fetch("/bridge/market",headers);
        if (result.session!=null) headers.put("Mcp-Session-Id",result.session);
        if (params==null) return null;
        String content=new String(result.data,StandardCharsets.UTF_8);
        if (!"text/event-stream".equals(result.type)) return response(new JSONObject(content),id);
        for (String event : content.split("\\r?\\n\\r?\\n")) {
            StringBuilder json=new StringBuilder();
            for (String line : event.split("\\r?\\n")) {
                if (line.startsWith("data:")) json.append(line.substring(5).trim()).append('\n');
            }
            if (json.length()==0) continue;
            JSONObject value=new JSONObject(json.toString());
            if (value.optInt("id")==id) return response(value,id);
        }
        throw new JSONException("No response");
    }

    private static JSONObject response(JSONObject message,int id) throws JSONException {
        if (message.optInt("id")!=id) throw new JSONException("Unexpected request ID");
        return message.getJSONObject("result");
    }
}

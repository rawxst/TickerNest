package app.stocktracker.india;

import java.util.*;
import org.json.*;

public final class DeviceQuoteTest {
    private static JSONObject row(String symbol) {
        return new JSONObject().put("symbol",symbol).put("lastTradedPrice",105).put("preClosePrice",100)
                .put("series","EQ").put("latestTimestamp","2026-12-22 09:25:12");
    }
    public static void main(String[] args) throws Exception {
        List<String> calls=new ArrayList<>();
        JSONObject result=new DeviceQuotes().collect(Arrays.asList("INFY","ITC","ICICIBANK","ITC","TCS",
                "NIFTY","BANKNIFTY","SENSEX","BAD!"),(tool,params)->{
            if(tool.equals("cm_get_equity_stocks")) {
                calls.add("prefix "+params.getString("symbolFilter"));
                return new JSONObject().put("stocks",new JSONArray().put(row("INFY")).put(row("ITC"))
                        .put(row("ICICIBANK").put("series","BE")).put(row("IRCTC")));
            }
            if(tool.equals("cm_get_live_indices")) {
                calls.add("indices");
                return new JSONObject().put("nseTimestamp","22-Dec-2026 09:25")
                        .put("indices",new JSONObject().put("group",new JSONArray()
                            .put(new JSONObject().put("indexName","NIFTY 50").put("last",100))
                            .put(new JSONObject().put("indexName","NIFTY BANK").put("last",200))));
            }
            String symbol=params.getString("symbol");
            calls.add(symbol);
            return new JSONObject().put("stock",row(symbol));
        });
        if(!calls.equals(Arrays.asList("indices","prefix I","ICICIBANK","TCS")))
            throw new AssertionError("Unexpected requests "+calls);
        JSONObject quotes=result.getJSONObject("quotes");
        if(quotes.length()!=6 || quotes.has("IRCTC") || !quotes.has("BANKNIFTY")
                || quotes.getJSONObject("INFY").getDouble("changePercent")!=5)
            throw new AssertionError("Wrong rows "+quotes);
        System.out.println("PASS six background quotes via four requests including one fallback");
    }
}

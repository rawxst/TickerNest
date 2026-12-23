package app.stocktracker.india;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Validate server responses before they reach local storage, widgets or alerts. */
final class HostedData {
    private static boolean live(JSONObject packet) {
        return "live".equals(packet.optString("mode")) && "gdf".equals(packet.optString("feedType"))
                && !packet.optBoolean("cached") && !packet.optBoolean("stale");
    }

    static long collect(JSONObject packet,Collection<String> requested,JSONObject output,long now)
            throws JSONException {
        if(!live(packet)) return 0;
        JSONObject prices=packet.optJSONObject("quotes");
        if(prices==null) return 0;
        long latest=0;
        for(String symbol:requested) {
            JSONObject row=prices.optJSONObject(symbol);
            if(row==null || !symbol.equals(row.optString("symbol")) || row.optBoolean("cached")
                    || row.optBoolean("lastKnown") || row.optBoolean("stale")) continue;
            double amount=row.optDouble("price");
            long asOf=row.optLong("asOf");
            if(!Double.isFinite(amount) || amount<=0 || asOf<=0 || asOf>now+60000L) continue;
            output.put(symbol,row);
            latest=Math.max(latest,asOf);
        }
        return latest;
    }

    static boolean history(JSONObject packet,String symbol,String range) {
        if(!live(packet) || !symbol.equals(packet.optString("symbol")) ||
                !range.equals(packet.optString("range"))) return false;
        JSONArray points=packet.optJSONArray("points");
        if(points==null || points.length()==0 || points.length()>366) return false;
        long previous=0;
        for(int i=0;i<points.length();i++) {
            JSONObject point=points.optJSONObject(i);
            if(point==null) return false;
            double price=point.optDouble("price");
            long time=point.optLong("time");
            if(!Double.isFinite(price) || price<=0 || time<=previous) return false;
            previous=time;
        }
        return true;
    }

    static JSONArray directory(JSONArray rows) {
        JSONArray accepted=new JSONArray();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<rows.length();i++) {
            JSONObject item=rows.optJSONObject(i);
            if(item==null) continue;
            String symbol=item.optString("symbol","");
            String name=item.optString("name","").trim();
            if(symbol.matches("[A-Z0-9][A-Z0-9&.-]{0,19}") && !name.isEmpty()
                    && name.length()<=180 && seen.add(symbol)) accepted.put(item);
        }
        return accepted;
    }
}

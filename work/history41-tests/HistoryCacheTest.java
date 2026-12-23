package app.stocktracker.india;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

public final class HistoryCacheTest {
    private static JSONObject sample() throws Exception {
        return new JSONObject().put("feedType","public").put("mode","live")
                .put("points",new JSONArray().put(new JSONObject().put("time",1).put("price",10).put("high",11))
                        .put(new JSONObject().put("time",2).put("price",12)))
                .put("notes",new JSONArray().put("example")).put("extra","not needed");
    }
    private static void check(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
    public static void main(String[] args) throws Exception {
        Context app = new Context();
        HistoryCache cache = new HistoryCache(app);
        JSONObject fresh = sample();
        cache.put("M&M","1W",fresh);
        JSONObject saved = new HistoryCache(app).get("M&M","1W");
        check(saved.getBoolean("cached") && saved.getLong("savedAt") > 0 && "cached".equals(saved.getString("mode")), "cache flags");
        check(!fresh.has("cached") && !saved.has("extra"),"independent snapshot");
        check(saved.getJSONArray("notes").length()==1 && saved.getJSONArray("points").getJSONObject(0).getInt("high")==11, "preserve notes and OHLC");
        cache.put("TEST","1D",sample());
        check(cache.get("TEST","1D")==null && app.preferences.getAll().size()==3,"skip intraday");
        cache.put("TEST","1W",saved);
        cache.put("TEST","1W",sample().put("symbol","WRONG"));
        cache.put("TEST","1W",sample().put("range","1Y"));
        cache.put("TEST","1W",sample().put("points",new JSONArray()));
        cache.put("TEST","1W",sample().put("notes",new JSONArray().put(new String(new char[66000]).replace('\0','x'))));
        JSONObject bad = sample();
        bad.getJSONArray("points").getJSONObject(1).put("price",-1);
        cache.put("TEST","1W",bad);
        bad.getJSONArray("points").getJSONObject(1).put("price",10).put("time",1);
        cache.put("TEST","1W",bad);
        JSONObject subscriber = sample().put("feedType","gdf");
        cache.put("TEST","1W",subscriber);
        check(cache.get("TEST","1W")==null,"reject unusable, direct subscription or wrong chart data");
        Server.address="https://one.example";
        check(cache.get("M&M","1W")==null,"isolate public chart");
        cache.put("TEST","1W",subscriber);
        check(cache.get("TEST","1W")!=null,"read hosted chart");
        Server.address="https://two.example";
        check(cache.get("TEST","1W")==null,"isolate hosted charts");
        Server.address="";
        check(cache.get("M&M","1W")==null,"evict old provider");
        cache.put("TEST","3M",sample());
        app.preferences.edit().putString("data:TEST/3M","{").apply();
        check(cache.get("TEST","3M")==null && app.preferences.getAll().size()==1,"remove corrupt entries");
        for (long delta : new long[]{-604800000L, 60000L}) {
            cache.put("TEST","1Y",sample());
            app.preferences.edit().putLong("TEST/1Y",System.currentTimeMillis()+delta).apply();
            check(cache.get("TEST","1Y")==null && app.preferences.getAll().size()==1,"expire old or future snapshots");
        }
        cache.put("FIRST","1M",sample());
        app.preferences.edit().putLong("FIRST/1M",System.currentTimeMillis()-5000).apply();
        for(int i=1;i<=16;i++) cache.put("X"+i,"1M",sample());
        check(cache.get("FIRST","1M")==null && app.preferences.getAll().size()==33,"evict oldest of 17 charts");
        cache.clear();
        check(app.preferences.getAll().isEmpty(),"clear storage");
        System.out.println("HistoryCache tests passed");
    }
}

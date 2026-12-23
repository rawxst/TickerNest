package app.stocktracker.india;

import java.util.Arrays;
import org.json.*;

public final class HostedDataTest {
    private static final long NOW=1800000000000L;
    private static JSONObject live() {
        return new JSONObject().put("mode","live").put("feedType","gdf");
    }
    private static JSONObject price(String symbol) {
        return new JSONObject().put("price",124.5).put("asOf",NOW).put("symbol",symbol);
    }
    private static void require(boolean ok) {
        if(!ok) throw new AssertionError("Invalid hosted data accepted or good data lost");
    }
    public static void main(String[] args) throws Exception {
        JSONObject quotes=new JSONObject().put("A",price("A")).put("B",price("C")).put("C",price("C").put("price",0))
                .put("D",price("D").put("stale",true)).put("E",price("E").put("asOf",NOW+61000L))
                .put("F",price("F").put("lastKnown",true)).put("G",price("G").put("cached",true))
                .put("IGNORED",price("IGNORED"));
        JSONObject packet=live().put("quotes",quotes), out=new JSONObject();
        require(HostedData.collect(packet,Arrays.asList("A","B","C","D","E","F","G"),out,NOW)==NOW);
        require(out.length()==1 && out.has("A"));
        for(JSONObject invalid:new JSONObject[]{live().put("mode","demo"),live().put("feedType","public"),
                live().put("cached",true),live().put("stale",true)}) {
            require(HostedData.collect(invalid.put("quotes",quotes),Arrays.asList("A"),new JSONObject(),NOW)==0);
        }
        JSONObject data=live().put("symbol","A").put("range","1M");
        JSONArray points=new JSONArray().put(new JSONObject().put("time",100).put("price",100));
        data.put("points",points);
        require(HostedData.history(data,"A","1M"));
        require(!HostedData.history(data,"B","1M") && !HostedData.history(data,"A","1W"));
        points.put(new JSONObject().put("time",90).put("price",101));
        require(!HostedData.history(data,"A","1M"));
        JSONObject valid=new JSONObject().put("symbol","M&M").put("name","Company");
        JSONArray rows=new JSONArray().put(valid).put(valid).put(new JSONObject().put("symbol","Z"))
                .put(new JSONObject().put("symbol","bad!").put("name","Wrong"));
        require(HostedData.directory(rows).length()==1);
        System.out.println("PASS hosted quote, history, directory and stale-data validation");
    }
}

import java.lang.reflect.Method;
import java.util.*;
import org.json.*;

public class PreviewTest {
    private static Method filter;
    private static JSONObject input() {
        return new JSONObject().put("mode","live").put("feedType","public")
                .put("symbol","INFY").put("range","1M")
                .put("points",new JSONArray().put(new JSONObject().put("time",100).put("price",100))
                        .put(new JSONObject().put("time",200).put("price",108)));
    }
    private static void expect(JSONObject data,boolean server,int count) throws Exception {
        JSONObject result=(JSONObject) filter.invoke(null,data,"INFY",server);
        if(result.getJSONArray("points").length()!=count) throw new AssertionError(data.toString());
    }
    public static void main(String[] args) throws Exception {
        filter=Class.forName("app.stocktracker.india.MarketEngine")
                .getDeclaredMethod("previewData",JSONObject.class,String.class,boolean.class);
        filter.setAccessible(true);
        expect(input(),false,2);
        expect(input().put("feedType","gdf"),true,2);
        expect(input().put("feedType","gdf"),false,0);
        expect(input(),true,0);
        expect(input().put("mode","demo"),false,0);
        expect(input().put("cached",true),false,0);
        expect(input().put("stale",true),false,0);
        expect(input().put("symbol","WIPRO"),false,0);
        expect(input().put("range","1D"),false,0);
        expect(input().put("points",new JSONArray()),false,0);
        JSONObject flat=input();
        flat.getJSONArray("points").getJSONObject(1).put("price",100);
        expect(flat,false,2);
        JSONObject bad=input();
        bad.getJSONArray("points").getJSONObject(1).put("price",-1);
        expect(bad,false,0);
        JSONObject duplicate=input();
        duplicate.getJSONArray("points").getJSONObject(1).put("time",100);
        expect(duplicate,false,0);
        Method choose=filter.getDeclaringClass().getDeclaredMethod("batchSymbols",Collection.class);
        choose.setAccessible(true);
        List<String> symbols=new ArrayList<>(Arrays.asList("INFY",null,"","bad!","..","INFY","M&M","ITC"));
        for(int i=0;i<20;i++) symbols.add("T"+i);
        String[] batch=(String[]) choose.invoke(null,symbols);
        if(batch.length!=12 || !"M&M".equals(batch[1]) || !"T8".equals(batch[11]))
            throw new AssertionError("Invalid preview group");
        Method read=filter.getDeclaringClass().getDeclaredMethod("previewBatch",JSONObject.class,String[].class,boolean.class);
        read.setAccessible(true);
        JSONObject response=new JSONObject().put("INFY",input()).put("M&M",input()).put("OTHER",input());
        Map<?,?> results=(Map<?,?>) read.invoke(null,response,batch,false);
        if(results.size()!=12 || results.containsKey("OTHER")) throw new AssertionError("Unrequested symbol");
        for(String symbol:batch) {
            int count=((JSONObject)results.get(symbol)).getJSONArray("points").length();
            if(count!=("INFY".equals(symbol) ? 2 : 0)) throw new AssertionError("Mixed response: "+symbol);
        }
        System.out.println("PASS preview data checks and partial-batch isolation");
    }
}

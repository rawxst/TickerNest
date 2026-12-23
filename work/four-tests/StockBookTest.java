package app.stocktracker.india;
import java.util.*;
import org.json.*;
public class StockBookTest {
    private static void check(boolean pass,String name) {
        if(!pass) throw new AssertionError(name);
        System.out.println("Pass — "+name);
    }

    private static class Counted extends JSONObject {
        int strings,numbers;
        @Override public String optString(String key,String fallback) {
            strings++;
            return super.optString(key,fallback);
        }
        @Override public double optDouble(String key,double fallback) {
            numbers++;
            return super.optDouble(key,fallback);
        }
    }

    private static void searchTests() throws Exception {
        StockBook book=new StockBook(new android.content.Context());
        book.quotes=new JSONObject("{OFF:{name:'Offline Company Limited'},SENSEX:{name:'BSE Sensex'}}");
        book.seedFromCache();
        check(book.search("line com",false).equals(Arrays.asList("OFF")) && book.index("SENSEX"),
                "Cached listings support substring search and index detection offline");
        book.directory(new JSONArray("[{symbol:'OTHER',name:'The Tata Store'},"
                +"{symbol:'TMPV',name:'Tata Motors Limited',shortName:'Tata Motors PV',featured:true},"
                +"{symbol:'TATASTEEL',name:'Steel maker'},"
                +"{symbol:'TATA',name:'Group'},"
                +"{symbol:'LT',name:'Larsen & Toubro Limited',aliases:['L&T','Tata partner']},"
                +"{symbol:'NIFTYIT',name:'Nifty IT',isIndex:true,publicOnly:true},"
                +"{symbol:'AB',name:'BC'},"
                +"{symbol:'ÜBER',name:'Über कंपनी'}]"));
        List<String> expected=Arrays.asList("TATA","TMPV","TATASTEEL","OTHER","LT");
        List<String> result=book.search(" taTa ",false);
        check(result.equals(expected),"Exact ticker precedes prefixes, substrings and aliases in directory order");
        result.remove("TMPV");
        check(book.search("TATA",false).equals(expected),"Chart comparisons can edit results without altering search cache");
        check(book.search("&t",false).equals(Arrays.asList("LT")) && book.search("aStee",false).equals(Arrays.asList("TATASTEEL")),
                "Alias punctuation and ticker substrings are indexed");
        check(book.search("abc",false).isEmpty(),"Adjacent pairs split across fields do not produce a match");
        check(book.search("ü",false).equals(Arrays.asList("ÜBER")) && book.search("पनी",false).equals(Arrays.asList("ÜBER")),
                "Single character and Unicode company searches");
        List<String> free=book.search("",false), paid=book.search("",true);
        check(!free.contains("SENSEX") && free.contains("NIFTYIT") && paid.contains("SENSEX")
                && !paid.contains("NIFTYIT") && free.indexOf("TMPV")<free.indexOf("OTHER"),
                "Empty search prioritizes featured listings and respects feed visibility");
        check("Tata Motors PV".equals(book.name("TMPV")) && "Larsen & Toubro".equals(book.name("LT")),
                "Display names use short name or strip the Limited suffix");
        book.search("L&T",false);
        book.directory(new JSONArray("[{symbol:'LT',name:'Revised Limited',aliases:['New alias']},"
                +"{symbol:'OFF',name:'Revised Offline Limited'}]"));
        check(book.search("L&T",false).isEmpty() && book.search("new alias",false).equals(Arrays.asList("LT"))
                && book.search("revised",false).equals(Arrays.asList("OFF","LT")) && "Revised".equals(book.name("LT")),
                "Directory updates invalidate cached results, replace aliases and retain insertion order");
        JSONArray full=new JSONArray();
        List<String> names=new ArrayList<>(),aliases=new ArrayList<>();
        for(int i=0;i<2500;i++) {
            String symbol="STOCK"+i;
            boolean named=i%7==0,alternate=i%19==0;
            JSONObject item=new JSONObject().put("symbol",symbol).put("name",(named ? "Group " : "Firm ")+i);
            if(alternate) item.put("aliases",new JSONArray().put("Former Group"));
            full.put(item);
            if(named) names.add(symbol);
            else if(alternate) aliases.add(symbol);
        }
        names.addAll(aliases);
        StockBook.Directory replacement=java.util.concurrent.CompletableFuture.supplyAsync(()->StockBook.buildDirectory(full)).get();
        check(!book.hasDirectory() && book.search("revised",false).size()==2,
                "Building the replacement on another thread keeps the current directory usable");
        book.replaceDirectory(replacement);
        check(book.hasDirectory() && book.search("revised",false).isEmpty() && book.info("LT")==null
                && book.search("group",false).equals(names) && book.search("STOCK2499",false).equals(Arrays.asList("STOCK2499")),
                "A complete 2,500-entry swap removes old listings and restores name, alias and ticker searches");
    }

    private static void lookupTests() throws Exception {
        StockBook book=new StockBook(new android.content.Context());
        book.saved.clear();
        Counted[] metadata=new Counted[100], quotes=new Counted[100];
        JSONArray directory=new JSONArray();
        for(int i=0;i<metadata.length;i++) {
            String symbol="ROW"+i;
            book.saved.add(symbol);
            metadata[i]=new Counted();
            directory.put(metadata[i].put("symbol",symbol).put("name","Firm "+(i*23%100)+" Limited"));
            quotes[i]=new Counted();
            book.quotes.put(symbol,quotes[i].put("price",i*31%100).put("changePercent",i*7%100));
        }
        book.directory(directory);
        for(Counted item:metadata) item.strings=0;
        book.search("fir",false);
        book.search("row3",false);
        book.watchRows(StockBook.Order.NAME,0);
        check(Arrays.stream(metadata).allMatch(item->item.strings==0),"Repeated search and name sort reuse all normalized metadata");
        book.watchRows(StockBook.Order.PRICE,0);
        check(Arrays.stream(quotes).allMatch(item->item.numbers==1),"Price sort reads each numeric key once");
        List<String> market=new ArrayList<>(book.saved);
        book.sortChanges(market,false);
        check(market.get(0).equals("ROW57") && Arrays.stream(quotes).allMatch(item->item.numbers==2),
                "Market change sort reads each numeric key once");
        book.sortChanges(market,true);
        check(market.get(0).equals("ROW0"),"Change sort supports ascending order");
        book.update(new JSONObject("{quotes:{ROW0:{price:1000,changePercent:200},ROW1:{price:1,changePercent:1}}}"),null);
        check(book.watchRows(StockBook.Order.PRICE,0).get(0).equals("ROW0")
                && book.watchRows(StockBook.Order.RISE,0).get(0).equals("ROW0"),
                "A new snapshot immediately changes both numeric sort orders");
    }

    public static void main(String[] args) throws Exception {
        android.content.Context context=new android.content.Context();
        context.prefs.values.put("watchlist","[\"WIPRO\",\"TCS\"]");
        StockBook book=new StockBook(context);
        book.migrate(null);
        book.select("Technology");
        book.saved.add("INFY");
        book.save();
        book=new StockBook(context);
        check(book.saved.size()==1 && book.saved.contains("INFY"),"Second list persists on restart");
        book.select("Favourites");
        check(book.saved.size()==2 && book.saved.contains("WIPRO"),"Original watchlist survives migration");
        book.move("TCS",0);
        check("TCS".equals(book.saved.iterator().next()),"Row order changes on move");
        String backup=book.backup();
        check(book.merge(backup)==2 && book.saved.size()==2,"Restore merges without duplicates");
        try {book.merge("{\"Favourites\":[\"Invalid symbol\"]}");throw new AssertionError("restore");}
        catch(JSONException good) {check(book.saved.size()==2,"Malformed backup leaves existing lists unchanged");}
        book.quotes=new JSONObject("{\"TCS\":{\"price\":200,\"asOf\":1234},\"NIFTY\":{\"price\":300,\"asOf\":1234}}");
        JSONObject fresh=new JSONObject("{\"WIPRO\":{\"price\":50,\"asOf\":4567}}");
        book.update(new JSONObject().put("quotes",fresh),null);
        check(book.stale("TCS") && book.asOf("TCS")==1234 && book.stale("NIFTY"),"Partial feed retains timestamp and flags old rows and index");
        check(!book.stale("WIPRO") && !fresh.has("TCS") && !fresh.has("NIFTY"),"Missing rows stay excluded from fresh alert input");
        book.update(new JSONObject("{\"quotes\":{\"TCS\":{\"price\":204,\"asOf\":7890}}}"),null);
        check(!book.stale("TCS") && book.asOf("TCS")==7890,"Restored live price clears saved label");
        book.saved.clear();
        Collections.addAll(book.saved,"WIPRO","MISSING","TCS","OLD","INFY","NIFTY","LT");
        book.directory(new JSONArray().put(new JSONObject().put("symbol","NIFTY").put("isIndex",true))
                .put(new JSONObject().put("symbol","LT").put("name","A Company")));
        book.quotes=new JSONObject("{WIPRO:{price:5,changePercent:2},TCS:{price:55,changePercent:-2},"+
                "INFY:{price:10,changePercent:2},NIFTY:{price:200,changePercent:0},"+
                "OLD:{price:500,changePercent:50,lastKnown:true},LT:{price:1,changePercent:-1}}");
        List<String> original=new ArrayList<>(book.saved);
        check(book.watchRows(StockBook.Order.RISE,0).equals(Arrays.asList("WIPRO","INFY","NIFTY","LT","TCS","MISSING","OLD")),
                "Day sort preserves ties and puts missing and old quotes last");
        check(book.watchRows(StockBook.Order.FALL,-1).equals(Arrays.asList("TCS","LT")),
                "Negative filter and ascending order");
        check(book.watchRows(StockBook.Order.PRICE,1).equals(Arrays.asList("INFY","WIPRO")),
                "Positive filter excludes old, missing and flat changes");
        check(book.watchRows(StockBook.Order.PRICE,0).equals(Arrays.asList("TCS","INFY","WIPRO","LT","NIFTY","MISSING","OLD")),
                "Price sort keeps index points separate from rupees");
        check(book.watchRows(StockBook.Order.LOW_PRICE,0).get(0).equals("LT"),"Ascending prices");
        check(book.watchRows(StockBook.Order.NAME,0).get(0).equals("LT"),"Name uses the displayed company name");
        check(book.watchRows(StockBook.Order.CUSTOM,0).equals(original),"Custom order survives all sorting and filtering");
        searchTests();
        lookupTests();
    }
}
class MarketWidget { static void watch(android.content.Context c,Collection<String> symbols) {} }
class Ui {static int DOWN=1,UP=2,MUTED=3;}

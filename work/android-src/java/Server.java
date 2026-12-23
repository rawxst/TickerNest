package app.stocktracker.india;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;

final class Server {
    static final ExecutorService pool = Executors.newFixedThreadPool(4);
    static String base(Context c) {
        String fixed=c.getString(R.string.market_server);
        return fixed.isEmpty() ? Theme.preferences(c).getString("server","") : fixed;
    }
    static boolean valid(String raw) {
        try {
            URI uri = new URI(raw);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost()!=null &&
                    uri.getUserInfo()==null && uri.getQuery()==null && uri.getFragment()==null;
        } catch (Exception bad) { return false; }
    }
    static String read(InputStream stream,int maxBytes) throws IOException {
        try (InputStream in=stream; ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            if (in==null) throw new IOException();
            byte[] buf=new byte[16384];
            for (int n;(n=in.read(buf))!=-1;) {
                if (bytes.size()+n>maxBytes) throw new IOException("Oversized response");
                bytes.write(buf,0,n);
            }
            return bytes.toString("UTF-8");
        }
    }

    static String get(Context c,String route) throws IOException {
        return get(base(c),route);
    }

    private static String get(String address,String route) throws IOException {
        if (!valid(address)) throw new IOException("Missing server");
        HttpsURLConnection conn=(HttpsURLConnection)new URL(address.replaceAll("/+$","")+"/v1/"+route).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("Accept","application/json");
        try {
            if (conn.getResponseCode()!=200) throw new IOException("Service unavailable");
            return read(conn.getInputStream(),4000000);
        } finally { conn.disconnect(); }
    }

    // A single replaceable file in private cache storage, never used for prices.
    // The length-prefixed origin also distinguishes two services on the same host.
    static synchronized JSONArray directory(Context context) throws IOException,JSONException {
        String origin=base(context);
        AtomicFile file=new AtomicFile(new File(context.getCacheDir(),"company-directory-v1"));
        try (DataInputStream in=new DataInputStream(file.openRead())) {
            long age=System.currentTimeMillis()-in.readLong();
            if(age>=0 && age<86400000L && origin.equals(in.readUTF())) {
                JSONArray saved=HostedData.directory(new JSONArray(read(in,4000000)));
                if(saved.length()>0) return saved;
            }
        } catch(IOException | JSONException ignored) { /* Empty or evicted cache. */ }
        String data=get(origin,"directory");
        JSONArray entries=HostedData.directory(new JSONArray(data));
        if(entries.length()==0) return entries;
        FileOutputStream stream=null;
        try {
            stream=file.startWrite();
            DataOutputStream out=new DataOutputStream(stream);
            out.writeLong(System.currentTimeMillis());
            out.writeUTF(origin);
            out.write(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch(IOException unavailable) { file.failWrite(stream); }
        return entries;
    }

    static JSONObject quotes(Context c,Collection<String> symbols) throws IOException,JSONException {
        LinkedHashSet<String> all = new LinkedHashSet<>(symbols);
        all.addAll(Arrays.asList(StockBook.FEATURED));
        Collections.addAll(all,"NIFTY","SENSEX","BANKNIFTY");
        return requestedQuotes(c,all);
    }

    static JSONObject requestedQuotes(Context c,Collection<String> symbols) throws IOException,JSONException {
        String origin=base(c);
        LinkedHashSet<String> all=new LinkedHashSet<>(symbols);
        all.remove("NIFTYIT");
        List<String> batch=new ArrayList<>(all);
        JSONObject data=null, quotes=new JSONObject();
        long latest=0;
        for (int i=0;i<batch.size();i+=100) {
            List<String> group=batch.subList(i,Math.min(batch.size(),i+100));
            JSONObject response=new JSONObject(get(origin,"quotes?symbols="+Uri.encode(String.join(",",group))));
            long stamp=HostedData.collect(response,group,quotes,System.currentTimeMillis());
            if(stamp>latest) { latest=stamp; data=response; }
        }
        if (quotes.length()==0 || data==null) throw new IOException("Empty quotes");
        if(!origin.equals(base(c))) throw new IOException("Source changed");
        return data.put("quotes",quotes).put("asOf",latest).put("sourceHost",origin);
    }
}

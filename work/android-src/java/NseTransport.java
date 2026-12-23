package app.stocktracker.india;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import javax.net.ssl.HttpsURLConnection;

/** Read-only market data requests for the NSE and the optional subscriber feed. */
final class NseTransport {
    private static final int MAX_RESULT_BYTES = 4 * 1024 * 1024;
    final byte[] data;
    final String type;
    final String session;
    final int status;

    private NseTransport(byte[] data, String type, String session, int status) {
        this.data = data;
        this.type = type;
        this.session = session;
        this.status = status;
    }

    static NseTransport subscription(String base, String key, Map<String, String> headers) throws IOException {
        Map<String, String> request = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        request.putAll(headers);
        String method = request.get("X-Tracker-Method");
        String params = request.get("X-Tracker-Params");
        if (method == null || !method.matches("GetLastQuoteArray|GetLastQuote|GetHistory|GetMarketMessages")
                || params == null || !params.matches("[A-Za-z0-9%&=+_.~-]{1,4096}")) {
            throw new IOException("Invalid quote request");
        }
        URL url = new URL(base + method + "/?accessKey=" + URLEncoder.encode(key, "UTF-8") + "&" + params);
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(8000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Provider unavailable");
            return new NseTransport(read(connection.getInputStream()), "application/json", null, 200);
        } finally {
            connection.disconnect();
        }
    }

    static NseTransport fetch(String path, Map<String, String> headers) throws IOException {
        String endpoint;
        switch (path) {
            case "/bridge/market": endpoint = "https://mcp.nseindia.in/cmmkt/mcp"; break;
            case "/bridge/history": endpoint = "https://mcp.nseindia.in/bhavcopy/cm/mcp"; break;
            case "/bridge/directory": endpoint = "https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv"; break;
            default: throw new IOException("Unknown data route");
        }
        HttpsURLConnection connection = (HttpsURLConnection) new URL(endpoint).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("User-Agent", "StockTracker/1.0 (Android)");
        boolean directory = path.equals("/bridge/directory");
        try {
            if (!directory) {
                Map<String, String> request = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                request.putAll(headers);
                String encoded = request.get("X-Tracker-Body");
                if (encoded == null || encoded.length() > 8192) throw new IOException("Invalid data request");
                byte[] body = Base64.getDecoder().decode(encoded);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setRequestProperty("Accept", "application/json, text/event-stream");
                for (String name : new String[] {"Mcp-Session-Id", "MCP-Protocol-Version"}) {
                    String value = request.get(name);
                    if (value != null && value.matches("[!-~]{1,512}")) connection.setRequestProperty(name, value);
                }
                try (OutputStream stream = connection.getOutputStream()) {
                    stream.write(body);
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status > 299) throw new IOException("Exchange returned status " + status);
            String contentType = connection.getContentType();
            String mime = directory ? "text/csv" :
                    contentType != null && contentType.contains("text/event-stream") ? "text/event-stream" : "application/json";
            byte[] data = status == 204 ? new byte[0] : read(connection.getInputStream());
            return new NseTransport(data, mime, connection.getHeaderField("Mcp-Session-Id"), status);
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] read(InputStream input) throws IOException {
        try (InputStream source = input; ByteArrayOutputStream dest = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = source.read(buffer)) != -1) {
                if (count + dest.size() > MAX_RESULT_BYTES) throw new IOException("Oversize exchange response");
                dest.write(buffer, 0, count);
            }
            return dest.toByteArray();
        }
    }
}

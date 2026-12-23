package app.stocktracker.india;

import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

final class TrackerClient extends WebViewClient {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    private final AssetManager assets;
    private final FeedSettings feeds;

    TrackerClient(AssetManager assets, FeedSettings feeds) {
        this.assets = assets;
        this.feeds = feeds;
    }

    private static boolean local(Uri uri) {
        return "https".equals(uri.getScheme()) && "appassets.androidplatform.net".equals(uri.getAuthority());
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        Uri uri = request.getUrl();
        return !local(uri) || !"/engine.html".equals(uri.getPath());
    }

    @Override
    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri uri = request.getUrl();
        String path = uri.getPath();
        if (!local(uri) || !"GET".equals(request.getMethod()) || path == null) return error(403);
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("X-Content-Type-Options", "nosniff");
        if (path.startsWith("/bridge/")) {
            if (request.isForMainFrame()) return error(403);
            try {
                NseTransport result;
                if (path.equals("/bridge/gdf")) {
                    FeedSettings.Connection account = feeds.current();
                    if (account == null) return error(403);
                    result = NseTransport.subscription(account.base, account.key, request.getRequestHeaders());
                } else {
                    result = NseTransport.fetch(path, request.getRequestHeaders());
                }
                if (result.session != null) headers.put("Mcp-Session-Id", result.session);
                return new WebResourceResponse(result.type, "UTF-8", result.status, "OK",
                        headers, new ByteArrayInputStream(result.data));
            } catch (IOException | IllegalArgumentException failure) {
                return error(503);
            }
        }

        if (!path.matches("/[a-z-]+\\.js") && !path.equals("/engine.html")) return error(404);
        if (request.isForMainFrame() && !path.equals("/engine.html")) return error(403);
        String mime = path.endsWith(".js") ? "application/javascript" : "text/html";
        headers.put("Content-Security-Policy", "default-src 'none'; script-src 'self'; "
                + "connect-src 'self'; frame-src 'none'; base-uri 'none'");
        try {
            return new WebResourceResponse(mime, "UTF-8",
                    200, "OK", headers, assets.open(path.substring(1)));
        } catch (IOException missing) {
            return error(404);
        }
    }

    private static WebResourceResponse error(int status) {
        return new WebResourceResponse("text/plain", "UTF-8", status, "Unavailable",
                new HashMap<>(), new ByteArrayInputStream(new byte[0]));
    }
}

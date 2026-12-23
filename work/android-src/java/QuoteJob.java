package app.stocktracker.india;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Network-constrained, cancellable periodic refresh. No continuous service or wake lock. */
public final class QuoteJob extends JobService {
    private static final int ID = 4104;
    private static final long PERIOD = 15 * 60_000L;
    private Thread worker;

    private static Set<String> requested(Context c) {
        Set<String> symbols = new LinkedHashSet<>();
        Collections.addAll(symbols,PriceAlerts.background(c).backgroundSymbols());
        if (MarketWidget.installed(c)) symbols.addAll(MarketWidget.symbols(c));
        symbols.removeIf(s -> !s.matches("[A-Z0-9&.-]{1,20}"));
        return symbols;
    }

    static boolean schedule(Context c) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler==null) return false;
        try {
            boolean scheduled = scheduler.getPendingJob(ID)!=null;
            if (requested(c).isEmpty()) {
                if (scheduled) scheduler.cancel(ID);
                return true;
            }
            if (scheduled) return true;
            JobInfo periodic = new JobInfo.Builder(ID,new ComponentName(c,QuoteJob.class))
                    .setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(PERIOD).build();
            return scheduler.schedule(periodic)==JobScheduler.RESULT_SUCCESS;
        } catch (IllegalStateException | SecurityException disabled) {
            return false;
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        List<String> symbols = new ArrayList<>(requested(this));
        if (symbols.isEmpty()) {
            schedule(this);
            return false;
        }
        String base = Server.base(this);
        Handler main = new Handler(Looper.getMainLooper());
        worker = new Thread(() -> {
            Thread current = Thread.currentThread();
            JSONObject fresh = null;
            try {
                if (base.isEmpty()) fresh = DeviceQuotes.load(symbols);
                else fresh = Server.requestedQuotes(this,symbols);
            } catch (IOException | JSONException | RuntimeException unavailable) {
                // A failed request must not fire alerts using cached prices.
            }
            JSONObject result=fresh;
            main.post(() -> {
                if (worker!=current) return;
                worker=null;
                if (result!=null && !result.optBoolean("cached") && !result.optBoolean("stale")
                        && "live".equals(result.optString("mode"))
                        && base.equals(Server.base(this))) {
                    Set<String> allowed = requested(this);
                    JSONObject quotes = result.optJSONObject("quotes");
                    if (!allowed.isEmpty() && quotes!=null) {
                        MarketWidget.merge(this,result);
                        long now=System.currentTimeMillis();
                        // Ignore stale server values, including previous-day closes.
                        for (java.util.Iterator<String> it=quotes.keys();it.hasNext();) {
                            String symbol=it.next();
                            JSONObject quote=quotes.optJSONObject(symbol);
                            long stamp=quote==null ? 0 : quote.optLong("asOf");
                            if (!allowed.contains(symbol) || stamp<now-45*60_000L || stamp>now+5*60_000L) it.remove();
                        }
                        PriceAlerts.background(this).checkBackground(quotes);
                    }
                }
                jobFinished(params,false);
                schedule(this);
            });
        },"price-check");
        worker.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (worker!=null) worker.interrupt();
        worker=null;
        return false;
    }
}

package app.stocktracker.india;

import org.json.JSONArray;
import org.json.JSONObject;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.TreeMap;

/** Exchange observations only. Comparisons never fill absent quotes or mix trading sessions. */
final class ChartSeries {
    static final ChartSeries EMPTY = new ChartSeries(0);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    final long[] times;
    final double[] prices;
    double[] open, high, low, peer;
    String symbol, peerSymbol;
    double min = Double.POSITIVE_INFINITY;
    double max = Double.NEGATIVE_INFINITY;
    long volumeCount;
    double volumeSum;

    private ChartSeries(int count) {
        times = new long[count];
        prices = new double[count];
    }

    int size() { return times.length; }

    private void include(double value) {
        min = Math.min(min, value);
        max = Math.max(max, value);
    }

    private static boolean validPrice(double value) {
        return Double.isFinite(value) && value > 0;
    }

    static ChartSeries parse(JSONArray points, boolean candles) {
        if (points == null) return EMPTY;
        TreeMap<Long,JSONObject> unique = new TreeMap<>();
        for (int i = 0; i < points.length(); i++) {
            JSONObject item = points.optJSONObject(i);
            if (item == null) continue;
            long time = item.optLong("time");
            double close = item.optDouble("price");
            if (time <= 0 || !validPrice(close)) continue;
            unique.put(time, item);
        }
        ChartSeries out = new ChartSeries(unique.size());
        if (candles) {
            out.open = new double[out.size()];
            out.low = new double[out.size()];
            out.high = new double[out.size()];
        }
        int i = 0;
        for (Map.Entry<Long,JSONObject> entry : unique.entrySet()) {
            JSONObject item = entry.getValue();
            double close = item.optDouble("price");
            out.times[i] = entry.getKey();
            out.prices[i] = close;
            out.include(close);
            double volume = item.optDouble("volume");
            if (Double.isFinite(volume) && volume >= 0) {
                out.volumeSum += volume;
                out.volumeCount++;
            }
            if (candles) {
                double o = item.optDouble("open");
                double h = item.optDouble("high");
                double l = item.optDouble("low");
                // Don't fabricate a bar or omit a session when historical OHLC is missing.
                if (!validPrice(o) || !validPrice(h) || !validPrice(l) ||
                        h < Math.max(o, close) || l > Math.min(o, close)) return EMPTY;
                out.open[i] = o;
                out.high[i] = h;
                out.low[i] = l;
                out.include(l);
                out.include(h);
            }
            i++;
        }
        return out;
    }

    private Map<Long,Double> sessions(boolean intraday) {
        TreeMap<Long,Double> values = new TreeMap<>();
        for (int i=0; i<size(); i++) {
            long key = intraday ? times[i] : Instant.ofEpochMilli(times[i]).atZone(IST).toLocalDate()
                    .atStartOfDay(IST).toInstant().toEpochMilli();
            values.put(key,prices[i]);
        }
        return values;
    }

    static ChartSeries compare(String name, ChartSeries left, String other, ChartSeries right, boolean intraday) {
        Map<Long,Double> a = left.sessions(intraday), b = right.sessions(intraday);
        a.keySet().retainAll(b.keySet());
        if (a.size() < 2) return EMPTY;
        ChartSeries out = new ChartSeries(a.size());
        out.symbol = name;
        out.peerSymbol = other;
        out.peer = new double[a.size()];
        long start = a.keySet().iterator().next();
        double first = a.get(start), second = b.get(start);
        int i = 0;
        for (long key : a.keySet()) {
            out.times[i] = key;
            out.prices[i] = 100 * (a.get(key) / first - 1);
            out.peer[i] = 100 * (b.get(key) / second - 1);
            out.include(out.prices[i]);
            out.include(out.peer[i]);
            i++;
        }
        return out;
    }
}

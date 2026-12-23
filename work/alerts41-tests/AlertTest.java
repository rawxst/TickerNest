import java.lang.reflect.Method;
import org.json.JSONObject;

// Run against the compiled app classes, with the real org.json JAR before android.jar.
public final class AlertTest {
    private static final long NOW = 1_800_000_000_000L;
    private static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        Method method = type.getDeclaredMethod(name, args);
        method.setAccessible(true);
        return method;
    }
    private static JSONObject quote(double price, long time) {
        return new JSONObject().put("price", price).put("asOf", time);
    }
    private static void expect(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
    public static void main(String[] args) throws Exception {
        Class<?> model = Class.forName("app.stocktracker.india.PriceAlerts$Alert");
        Method read = method(model, "fromJson", JSONObject.class);
        Method write = method(model, "toJson");
        Method active = method(model, "active");
        Method edit = method(model, "edited", boolean.class, double.class, long.class);
        Method toggle = method(model, "toggle", long.class);
        Method check = method(model, "check", JSONObject.class, long.class);
        Method parse = method(model.getDeclaringClass(), "parseTarget", String.class);
        Method valid = method(model.getDeclaringClass(), "goodPrice", double.class);
        for (String bad : new String[]{"", ".", "0", "-1", "12.345", "1,000", "1e3", "1.2.3", "NaN"}) {
            expect(!(boolean) valid.invoke(null, parse.invoke(null, bad)), "invalid input " + bad);
        }
        expect((double) parse.invoke(null, "110.25") == 110.25, "decimal price");
        JSONObject legacy = new JSONObject().put("id","saved").put("symbol","INFY")
                .put("mode","market").put("direction","above").put("target",100);
        Object alert = read.invoke(null, legacy);
        expect((boolean) active.invoke(alert), "legacy active");
        for (JSONObject bad : new JSONObject[]{null, new JSONObject().put("price",100),
                quote(100,NOW-45*60_000L-1), quote(100,NOW+1), quote(99,NOW),
                quote(100,NOW).put("cached",true), quote(100,NOW).put("lastKnown",true),
                quote(100,NOW).put("stale",true)}) {
            expect(!(boolean) check.invoke(alert, bad, NOW), "stale or unmatched quote " + bad);
        }
        expect((boolean) check.invoke(alert, quote(100,NOW), NOW), "above inclusive");
        alert = read.invoke(null, write.invoke(alert));
        expect(!(boolean) check.invoke(alert, quote(101,NOW+1), NOW+1), "only once after restart");
        toggle.invoke(alert, NOW+1);
        JSONObject rearmed = (JSONObject) write.invoke(alert);
        expect(!rearmed.has("triggeredAt") && !rearmed.has("triggeredPrice"), "re-arm clears trigger");
        alert = read.invoke(null, rearmed);
        expect((boolean) active.invoke(alert), "re-armed after restart");
        expect(!(boolean) check.invoke(alert, quote(100,NOW), NOW+2), "old quote after re-arm");
        toggle.invoke(alert, NOW+2);
        Object edited = edit.invoke(alert, false, 110.25, NOW+3);
        expect(((JSONObject) write.invoke(alert)).getDouble("target")==100, "original untouched");
        JSONObject saved = (JSONObject) write.invoke(edited);
        expect(saved.getString("id").equals("saved") && saved.getString("direction").equals("below")
                && saved.getDouble("target")==110.25 && saved.getBoolean("paused"), "paused edit");
        alert = read.invoke(null,saved);
        expect(!(boolean) active.invoke(alert), "paused after restart");
        expect(!(boolean) check.invoke(alert, quote(110,NOW+4), NOW+4), "paused quote");
        toggle.invoke(alert,NOW+5);
        expect(!(boolean) check.invoke(alert, quote(110,NOW+5), NOW+6), "old quote after resume");
        expect(!(boolean) check.invoke(alert, quote(111,NOW+6), NOW+6), "wrong direction");
        expect((boolean) check.invoke(alert, quote(110.25,NOW+7), NOW+7), "below inclusive");
        Object demo = read.invoke(null,legacy.put("mode","demo"));
        toggle.invoke(demo,NOW);
        expect(!(boolean) active.invoke(demo), "legacy demo inactive");
        System.out.println("PASS validation, legacy alerts, quote freshness, one-shot, re-arm, edit, pause, resume, persistence");
    }
}

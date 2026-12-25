package app.stocktracker.india;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.math.BigDecimal;
import java.lang.ref.WeakReference;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import static app.stocktracker.india.Ui.*;

public final class PriceAlerts {
    public static final String SHOW_ALERTS = "app.stocktracker.india.SHOW_ALERTS";
    public static final String SHOW_WATCHLIST = "app.stocktracker.india.SHOW_WATCHLIST";
    public static final int NOTIFICATION_PERMISSION_REQUEST = 30;

    private static final String CHANNEL = "price_alerts";
    private static final String STORAGE_KEY = "alerts_v1";
    private static final String MIGRATION_KEY = "web_alerts_imported";
    private static final String PHONE_KEY = "phone_notifications";
    private static final String BACKGROUND_KEY = "background_checks";
    private static final String ASKED_KEY = "notification_permission_asked";
    private static final int GOLD = Ui.AMBER;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Locale INDIA = new Locale("en", "IN");

    // Job callbacks and the Activity both mutate alerts only on the main thread.
    private static WeakReference<PriceAlerts> current = new WeakReference<>(null);
    private final Context context;
    private final Activity activity;
    private final Runnable onChange;
    private final SharedPreferences preferences;
    private final NotificationManager notifications;
    private final Typeface font;
    private final ArrayList<Alert> alerts = new ArrayList<>();
    private final android.icu.text.NumberFormat prices = android.icu.text.NumberFormat.getCurrencyInstance(INDIA);
    private final android.icu.text.NumberFormat points = android.icu.text.NumberFormat.getNumberInstance(INDIA);
    private final SimpleDateFormat date = new SimpleDateFormat("d MMM yyyy, h:mm a 'IST'", INDIA);
    private JSONObject latestQuotes;
    private boolean lastPhoneState;

    public PriceAlerts(Activity activity, Runnable onChange) {
        this((Context) activity,onChange);
        current = new WeakReference<>(this);
    }

    private PriceAlerts(Context context, Runnable onChange) {
        this.context = context;
        this.activity = context instanceof Activity ? (Activity) context : null;
        this.onChange = onChange;
        preferences = context.getSharedPreferences("native_price_alerts", Context.MODE_PRIVATE);
        notifications = context.getSystemService(NotificationManager.class);
        font = activity==null ? null : activity.getResources().getFont(R.font.dm_sans);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Price alerts",
                NotificationManager.IMPORTANCE_DEFAULT));
        points.setMinimumFractionDigits(2);
        points.setMaximumFractionDigits(2);
        date.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        lastPhoneState = phoneNotificationsOn();

        JSONArray stored = parseList(preferences.getString(STORAGE_KEY, "[]"));
        if (stored != null) importFrom(stored);
    }

    static PriceAlerts background(Context c) {
        PriceAlerts alerts = current.get();
        return alerts != null && !alerts.activity.isDestroyed() ? alerts
                : new PriceAlerts(c.getApplicationContext(),() -> {});
    }

    String[] backgroundSymbols() {
        return preferences.getBoolean(BACKGROUND_KEY,false) && phoneNotificationsOn() ? symbols() : new String[0];
    }

    void checkBackground(JSONObject quotes) {
        if (backgroundSymbols().length>0) evaluate(quotes);
    }

    public void migrate(String alertsJson) {
        if (preferences.getBoolean(MIGRATION_KEY, false)) return;
        JSONArray legacy = parseList(alertsJson);
        if (legacy == null) return;
        int previousCount = alerts.size();
        importFrom(legacy);
        preferences.edit().putString(STORAGE_KEY, serialize())
                .putBoolean(MIGRATION_KEY, true).apply();
        if (alerts.size() != previousCount) onChange.run();
    }

    private static JSONArray parseList(String json) {
        if (json == null) return null;
        try {
            Object result = new JSONTokener(json).nextValue();
            if (result instanceof String) result = new JSONTokener((String) result).nextValue();
            return result instanceof JSONArray ? (JSONArray) result : null;
        } catch (JSONException invalid) {
            return null;
        }
    }

    private void importFrom(JSONArray list) {
        Set<String> seen = new LinkedHashSet<>();
        for (Alert alert : alerts) seen.add(alert.id);
        for (int i = 0; i < list.length(); i++) {
            Alert alert = Alert.fromJson(list.optJSONObject(i));
            if (alert != null && seen.add(alert.id)) alerts.add(alert);
        }
    }

    public String[] symbols() {
        Set<String> active = new LinkedHashSet<>();
        for (Alert alert : alerts) {
            if (alert.active()) active.add(alert.symbol);
        }
        return active.toArray(new String[0]);
    }

    public void check(JSONObject quotes) {
        latestQuotes = quotes;
        evaluate(quotes);
    }

    private void evaluate(JSONObject quotes) {
        if (quotes == null) return;
        ArrayList<Alert> fired = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Alert alert : alerts) {
            if (alert.check(quotes.optJSONObject(alert.symbol), now)) fired.add(alert);
        }
        if (fired.isEmpty()) return;
        save();
        announce(fired.get(0), fired.size());
    }

    private static double freshPrice(JSONObject quote, long now) {
        if (quote == null || quote.optBoolean("cached") || quote.optBoolean("lastKnown")
                || quote.optBoolean("stale")) return Double.NaN;
        long stamp = quote.optLong("asOf");
        // Future timestamps could otherwise trigger the same quote again after a re-arm.
        if (stamp <= 0 || stamp < now - 45 * 60_000L || stamp > now) return Double.NaN;
        return quote.optDouble("price", Double.NaN);
    }

    private String serialize() {
        JSONArray saved = new JSONArray();
        for (Alert alert : alerts) saved.put(alert.toJson());
        return saved.toString();
    }

    private void save() {
        preferences.edit().putString(STORAGE_KEY, serialize()).apply();
        if (activity!=null) QuoteJob.schedule(context);
        onChange.run();
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationChannel channel = notifications.getNotificationChannel(CHANNEL);
        return notifications.areNotificationsEnabled() && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private boolean phoneNotificationsOn() {
        return preferences.getBoolean(PHONE_KEY, false) && notificationsAllowed();
    }

    private void toggleNotifications() {
        if (phoneNotificationsOn()) {
            preferences.edit().putBoolean(PHONE_KEY, false).putBoolean(BACKGROUND_KEY,false).apply();
            QuoteJob.schedule(context);
            onChange.run();
            return;
        }
        preferences.edit().putBoolean(PHONE_KEY, true).apply();
        if (notificationsAllowed()) {
            onChange.run();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && (!preferences.getBoolean(ASKED_KEY, false)
                || activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            preferences.edit().putBoolean(ASKED_KEY, true).apply();
            activity.requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS },
                    NOTIFICATION_PERMISSION_REQUEST);
            return;
        }
        NotificationChannel channel = notifications.getNotificationChannel(CHANNEL);
        boolean blockedChannel = notifications.areNotificationsEnabled() && channel != null
                && channel.getImportance() == NotificationManager.IMPORTANCE_NONE;
        Intent settings = new Intent(blockedChannel ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
        if (blockedChannel) settings.putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL);
        activity.startActivity(settings);
    }

    public void permissionResult() {
        QuoteJob.schedule(context);
        onChange.run();
        if (!notificationsAllowed()) toast("Price alerts will still appear inside TickerNest.");
    }

    public void refreshNotificationState() {
        QuoteJob.schedule(context);
        boolean current = phoneNotificationsOn();
        if (current != lastPhoneState) {
            lastPhoneState = current;
            onChange.run();
        }
    }

    private void announce(Alert alert, int count) {
        String message = count == 1 ? alert.name + " reached " + format(alert.triggeredPrice, alert.index) + "."
                : count + " price alerts were triggered.";
        if (activity!=null && activity.hasWindowFocus()) toast(message);
        if (!phoneNotificationsOn()) return;
        Intent showAlerts = new Intent(context, MainActivity.class).setAction(SHOW_ALERTS)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 0, showAlerts,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification note = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.price_notice)
                .setContentTitle(count == 1 ? "Price alert" : "Price alerts")
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            notifications.notify(alert.id, 1, note);
        } catch (SecurityException ignored) {
            // The user may have revoked permission after this alert fired.
        }
    }

    public View content(Runnable chooseStock) {
        LinearLayout body = column();
        if (alerts.isEmpty()) {
            LinearLayout empty = card();
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(dp(22), dp(28), dp(22), dp(24));
            FrameLayout illustration = new FrameLayout(activity);
            illustration.setBackground(Ui.bg(activity, LIGHT, 36));
            FrameLayout.LayoutParams bell = new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER);
            illustration.addView(Ui.icon(activity, "bell", ACCENT, 34), bell);
            View accent = new View(activity);
            accent.setBackground(Ui.bg(activity, GOLD, 7));
            FrameLayout.LayoutParams dot = new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.TOP | Gravity.RIGHT);
            dot.setMargins(0, dp(8), dp(9), 0);
            illustration.addView(accent, dot);
            illustration.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            empty.addView(illustration, new LinearLayout.LayoutParams(dp(72), dp(72)));
            TextView title = label("No price alerts yet", 20, INK, 700);
            title.setGravity(Gravity.CENTER);
            append(empty, title, 15);
            TextView description = label("Choose a stock and set a target price.", 14, MUTED, 400);
            description.setGravity(Gravity.CENTER);
            append(empty, description, 6);
            append(empty, button("Choose a stock", true, chooseStock), 20);
            append(body, empty, 0);
        } else {
            append(body, button("Create alert", true, chooseStock), 0);
            for (Alert alert : alerts) append(body, alertCard(alert), 16);
        }

        LinearLayout phone = card();
        append(phone, label("Phone notifications", 16, INK, 700), 0);
        append(phone, label("Each alert fires once. Enable notifications for alerts outside the app.", 14, MUTED, 400), 6);
        boolean enabled = phoneNotificationsOn();
        lastPhoneState = enabled;
        append(phone, button(enabled ? "Turn off phone notifications" : "Enable phone notifications",
                false, this::toggleNotifications), 14);
        if (enabled) {
            boolean running = preferences.getBoolean(BACKGROUND_KEY,false);
            append(phone,label("Background checks",16,INK,700),20);
            String source = Server.base(activity).isEmpty() ? "NSE" : "your configured server";
            append(phone,label("Send alert symbols to "+source+" about every 15 minutes, even when the app is closed. Android may delay checks. Brief price changes can be missed.",14,MUTED,400),6);
            append(phone,button(running ? "Stop background checks" : "Enable background checks",false,() -> {
                preferences.edit().putBoolean(BACKGROUND_KEY,!running).apply();
                if (!QuoteJob.schedule(context)) {
                    preferences.edit().putBoolean(BACKGROUND_KEY,false).apply();
                    toast("Android could not schedule checks.");
                }
                onChange.run();
            }),14);
        }
        append(body, phone, 14);
        return body;
    }

    private View alertCard(Alert alert) {
        boolean fired = alert.triggeredAt > 0;
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout icon = new FrameLayout(activity);
        int firedBg = Theme.dark(activity) ? 0xFF15382F : 0xFFEAF6EF;
        int tint = fired ? UP : alert.paused ? MUTED : ACCENT;
        int surface = fired ? firedBg : alert.paused ? PAPER : LIGHT;
        icon.setBackground(Ui.bg(activity, surface, 12));
        icon.addView(Ui.icon(activity, fired ? "check" : alert.paused ? "clock" : "bell", tint, 20),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        head.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout identity = column();
        append(identity, label(alert.name, 16, INK, 700), 0);
        append(identity, label(alert.symbol, 12, MUTED, 500), 3);
        LinearLayout.LayoutParams identitySize = new LinearLayout.LayoutParams(0, WRAP, 1);
        identitySize.setMarginStart(dp(10));
        head.addView(identity, identitySize);
        String remove=String.format(Locale.ROOT,Words.tr("Delete %s?"),alert.name);
        head.addView(iconButton("trash",remove,()->HoldDelete.show(activity,remove,
                Words.tr("This removes the price alert from this device."),()->{
            if(!alerts.remove(alert)) return;
            notifications.cancel(alert.id, 1);
            save();
            toast("Price alert removed.");
        })), new LinearLayout.LayoutParams(dp(48), dp(48)));
        append(card, head, 0);
        append(card, label((alert.above ? "At or above " : "At or below ") + format(alert.target, alert.index),
                19, INK, 600), 16);

        String statusName = fired ? (alert.demo ? "Demo · triggered" : "Triggered")
                : (alert.demo ? "Demo · inactive" : alert.paused ? "Paused" : "Active");
        TextView status = label(statusName, 12, alert.demo ? 0xFF794907 : tint, 700);
        status.setBackground(Ui.bg(activity, alert.demo ? 0xFFFFF3DC : surface, 8));
        status.setPadding(dp(10), dp(5), dp(10), dp(5));
        LinearLayout.LayoutParams chipSize = new LinearLayout.LayoutParams(WRAP, WRAP);
        chipSize.topMargin = dp(9);
        card.addView(status, chipSize);
        if (fired) {
            String triggerPrice = goodPrice(alert.triggeredPrice) ? format(alert.triggeredPrice, alert.index) + " · " : "";
            append(card, label(triggerPrice + date.format(new Date(alert.triggeredAt)), 12, MUTED, 400), 7);
        }
        if (!alert.demo) {
            LinearLayout actions = Ui.row(activity);
            Button edit = button("Edit alert", false, () -> {
                JSONObject quote = latestQuotes == null ? null : latestQuotes.optJSONObject(alert.symbol);
                editor(alert.symbol, alert.name, freshPrice(quote, System.currentTimeMillis()), alert.index, alert);
            });
            Button toggle = button(fired ? "Re-arm" : alert.paused ? "Resume" : "Pause", false, () -> {
                if (fired && duplicate(alert, alert.symbol, alert.above, alert.target)) {
                    toast("Already saved for this stock.");
                    return;
                }
                if (fired) notifications.cancel(alert.id, 1);
                alert.toggle(System.currentTimeMillis());
                save();
                toast(fired ? "Alert re-armed." : alert.paused ? "Alert paused." : "Alert resumed.");
            });
            Ui.add(actions, edit, 0, WRAP);
            Ui.gap(actions, 10);
            Ui.add(actions, toggle, 0, WRAP);
            append(card, actions, 12);
        }
        return card;
    }

    private boolean duplicate(Alert original, String ticker, boolean above, double amount) {
        for (Alert other : alerts) {
            if (other != original && !other.demo && other.triggeredAt == 0 && other.symbol.equals(ticker)
                    && other.above == above && other.target == amount) return true;
        }
        return false;
    }

    public void open(String symbol, String name, double currentPrice, boolean isIndex) {
        if (symbol == null || symbol.trim().isEmpty()) return;
        String ticker = symbol.trim().toUpperCase(Locale.ROOT);
        String title = name == null || name.trim().isEmpty() ? ticker : name.trim();
        editor(ticker, title, currentPrice, isIndex, null);
    }

    private void editor(String ticker, String title, double currentPrice, boolean isIndex, Alert original) {
        boolean editing = original != null;
        boolean paused = editing && original.paused;
        boolean fired = editing && original.triggeredAt > 0;
        Dialog sheet = new Dialog(activity);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setCanceledOnTouchOutside(true);

        LinearLayout form = column();
        form.setPadding(dp(20), dp(14), dp(20), dp(24));
        GradientDrawable surface = Ui.bg(activity, SURFACE, 22);
        int radius = dp(22);
        surface.setCornerRadii(new float[] { radius, radius, radius, radius, 0, 0, 0, 0 });
        form.setBackground(surface);
        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView sheetTitle = label(fired ? "Edit and re-arm" : editing ? "Edit alert" : "Create price alert", 22, INK, 700);
        if (Build.VERSION.SDK_INT >= 28) sheetTitle.setAccessibilityHeading(true);
        heading.addView(sheetTitle, new LinearLayout.LayoutParams(0, WRAP, 1));
        heading.addView(iconButton("close", Words.tr("Close price alert"), sheet::dismiss),
                new LinearLayout.LayoutParams(dp(48), dp(48)));
        append(form, heading, 0);
        append(form, label(title, 16, INK, 600), 2);
        append(form, label(goodPrice(currentPrice) ? "Current quote  " + format(currentPrice, isIndex)
                : "Current quote unavailable", 13, MUTED, 400), 5);

        append(form, label("Condition", 14, INK, 700), 20);
        RadioGroup conditions = new RadioGroup(activity);
        conditions.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton above = option("At or above");
        RadioButton below = option("At or below");
        conditions.addView(above, new RadioGroup.LayoutParams(0, WRAP, 1));
        conditions.addView(below, new RadioGroup.LayoutParams(0, WRAP, 1));
        conditions.check(editing && !original.above ? below.getId() : above.getId());
        append(form, conditions, 2);

        EditText target = new EditText(activity);
        target.setId(View.generateViewId());
        target.setSingleLine(true);
        target.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        target.setImeOptions(EditorInfo.IME_ACTION_DONE);
        target.setTypeface(font);
        target.setTextSize(17);
        target.setTextColor(INK);
        target.setHintTextColor(MUTED);
        target.setHint("0.00");
        if (editing) {
            target.setText(BigDecimal.valueOf(original.target).stripTrailingZeros().toPlainString());
            target.setSelection(target.length());
        }
        target.setPadding(dp(14), 0, dp(14), 0);
        target.setMinHeight(dp(52));
        target.setBackground(outline(PAPER, 12));
        TextView targetLabel = label(isIndex ? "Target level (points)" : "Target price (₹)", 14, INK, 700);
        targetLabel.setLabelFor(target.getId());
        append(form, targetLabel, 12);
        append(form, target, 7);
        append(form, label(paused ? "This alert stays paused until you resume it."
                : "Checks for a new quote after you save.", 13, MUTED, 400), 10);

        Runnable submit = () -> {
            double amount = parseTarget(target.getText().toString());
            if (!goodPrice(amount)) {
                target.setError(Words.tr("Enter a positive target with up to two decimal places."));
                target.requestFocus();
                return;
            }
            boolean atOrAbove = conditions.getCheckedRadioButtonId() == above.getId();
            if (duplicate(original, ticker, atOrAbove, amount)) {
                target.setError(Words.tr("Already saved for this stock."));
                return;
            }
            // Do not re-arm a target that fired while the user was editing it.
            if (editing && !fired && original.triggeredAt > 0) {
                sheet.dismiss();
                toast("Triggered");
                return;
            }
            long now = System.currentTimeMillis();
            if (editing) {
                int position = alerts.indexOf(original);
                if (position < 0) { sheet.dismiss(); return; }
                alerts.set(position, original.edited(atOrAbove, amount, now));
                if (fired) notifications.cancel(original.id, 1);
            } else {
                Alert created = new Alert(UUID.randomUUID().toString(), ticker, title, isIndex,
                        false, atOrAbove, amount, 0, Double.NaN);
                created.armedAfter = now;
                alerts.add(0, created);
            }
            sheet.dismiss();
            save();
            toast(fired ? "Alert re-armed." : editing ? "Alert updated." : "Price alert saved.");
        };
        target.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            submit.run();
            return true;
        });
        append(form, button(fired ? "Re-arm" : editing ? "Save changes" : "Save price alert", true, submit), 18);
        form.setFocusableInTouchMode(true);
        form.requestFocus();

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form, new ScrollView.LayoutParams(MATCH, WRAP));
        sheet.setContentView(scroll);
        Window window = sheet.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.45f);
            window.setGravity(Gravity.BOTTOM);
            window.setWindowAnimations(android.animation.ValueAnimator.areAnimatorsEnabled() ? R.style.SheetMotion : 0);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        sheet.show();
        if (window != null) window.setLayout(MATCH, WRAP);
    }

    private static double parseTarget(String input) {
        try {
            char localPoint = DecimalFormatSymbols.getInstance().getDecimalSeparator();
            String decimal = input.trim().replace(localPoint, '.').replace(',', '.');
            if (!decimal.matches("[\\p{Nd}.]+")) return Double.NaN;
            BigDecimal value = new BigDecimal(decimal);
            return value.scale() <= 2 ? value.doubleValue() : Double.NaN;
        } catch (NumberFormatException invalid) {
            return Double.NaN;
        }
    }

    private static boolean goodPrice(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private String format(double value, boolean index) {
        return index ? points.format(value) + " pts" : prices.format(value);
    }

    private int dp(int size) {
        return Ui.dp(activity, size);
    }

    private TextView label(String value, int size, int color, int weight) {
        return Ui.text(activity, value, size, color, weight);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void append(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH, WRAP);
        size.topMargin = dp(margin);
        parent.addView(child, size);
    }

    private GradientDrawable outline(int color, int radius) {
        GradientDrawable background = Ui.bg(activity, color, radius);
        background.setStroke(dp(1), LINE);
        return background;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackground(Ui.bg(activity,PAPER,20));
        return card;
    }

    private Button button(String title, boolean primary, Runnable action) {
        Button button = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        button.setAllCaps(false);
        button.setText(Words.tr(title));
        button.setTextSize(14);
        button.setTypeface(font);
        button.setFontVariationSettings("'wght' 650");
        button.setTextColor(primary ? ON_AMBER : INK);
        button.setMinHeight(dp(48));
        button.setPadding(dp(15), dp(8), dp(15), dp(8));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(INK,25)),
                primary ? Ui.bg(activity, AMBER, 14) : outline(SURFACE, 12), null));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private FrameLayout iconButton(String icon, String title, Runnable action) {
        FrameLayout button = new FrameLayout(activity);
        button.setContentDescription(title);
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName(Button.class.getName());
            }
        });
        button.setFocusable(true);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(INK,25)), null,
                Ui.bg(activity, WHITE, 12)));
        button.addView(Ui.icon(activity, icon, MUTED, 20),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private RadioButton option(String title) {
        RadioButton button = new RadioButton(activity);
        button.setId(View.generateViewId());
        button.setText(Words.tr(title));
        button.setTextSize(14);
        button.setTypeface(font);
        button.setTextColor(INK);
        button.setMinHeight(dp(48));
        button.setButtonTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} },
                new int[] { ACCENT, MUTED }));
        return button;
    }

    private void toast(String value) {
        Toast.makeText(activity, Words.tr(value), Toast.LENGTH_SHORT).show();
    }

    private static final class Alert {
        final String id;
        final String symbol;
        final String name;
        final boolean index;
        final boolean demo;
        final boolean above;
        final double target;
        long triggeredAt;
        double triggeredPrice;
        boolean paused;
        long armedAfter;

        Alert(String id, String symbol, String name, boolean index, boolean demo, boolean above,
              double target, long triggeredAt, double triggeredPrice) {
            this.id = id;
            this.symbol = symbol;
            this.name = name;
            this.index = index;
            this.demo = demo;
            this.above = above;
            this.target = target;
            this.triggeredAt = triggeredAt;
            this.triggeredPrice = triggeredPrice;
        }

        boolean active() {
            return !demo && !paused && triggeredAt == 0;
        }

        Alert edited(boolean above, double target, long now) {
            Alert result = new Alert(id, symbol, name, index, demo, above, target, 0, Double.NaN);
            result.paused = paused;
            result.armedAfter = now;
            return result;
        }

        void toggle(long now) {
            if (demo) return;
            if (active()) {
                paused = true;
                return;
            }
            paused = false;
            armedAfter = now;
            triggeredAt = 0;
            triggeredPrice = Double.NaN;
        }

        boolean check(JSONObject quote, long timestamp) {
            if (!active() || quote == null || quote.optLong("asOf") <= armedAfter) return false;
            double value = freshPrice(quote, timestamp);
            if (!goodPrice(value) || (above ? value < target : value > target)) return false;
            triggeredAt = timestamp;
            triggeredPrice = value;
            return true;
        }

        static Alert fromJson(JSONObject data) {
            if (data == null) return null;
            String id = data.optString("id");
            String symbol = data.optString("symbol").trim().toUpperCase(Locale.ROOT);
            String mode = data.optString("mode");
            String direction = data.optString("direction");
            double target = data.optDouble("target", Double.NaN);
            if (id.isEmpty() || symbol.isEmpty() || (!mode.equals("demo") && !mode.equals("market"))
                    || (!direction.equals("above") && !direction.equals("below")) || !goodPrice(target)) return null;
            Alert alert = new Alert(id, symbol, data.optString("name", symbol), data.optBoolean("isIndex"),
                    mode.equals("demo"), direction.equals("above"), target, Math.max(0, data.optLong("triggeredAt")),
                    data.optDouble("triggeredPrice", Double.NaN));
            alert.paused = !alert.demo && alert.triggeredAt == 0 && data.optBoolean("paused");
            alert.armedAfter = Math.max(0, data.optLong("armedAfter"));
            return alert;
        }

        JSONObject toJson() {
            try {
                JSONObject data = new JSONObject().put("id", id).put("symbol", symbol).put("name", name)
                        .put("isIndex", index).put("mode", demo ? "demo" : "market")
                        .put("direction", above ? "above" : "below").put("target", target);
                if (triggeredAt > 0) data.put("triggeredAt", triggeredAt);
                if (goodPrice(triggeredPrice)) data.put("triggeredPrice", triggeredPrice);
                if (paused) data.put("paused", true);
                if (armedAfter > 0) data.put("armedAfter", armedAfter);
                return data;
            } catch (JSONException invalid) {
                throw new IllegalStateException("Invalid price alert", invalid);
            }
        }
    }
}

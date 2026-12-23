package app.stocktracker.india;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.webkit.JavascriptInterface;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.net.URI;
import java.net.URISyntaxException;

/** The paid feed is opt-in and its credentials last only for this activity. */
final class FeedSettings {
    static final class Connection {
        final String base;
        final String key;

        Connection(String base, String key) throws URISyntaxException {
            URI address = new URI(base);
            if (!"https".equalsIgnoreCase(address.getScheme()) || address.getHost() == null
                    || address.getUserInfo() != null || address.getQuery() != null || address.getFragment() != null) {
                throw new URISyntaxException(base, "Expected an HTTPS base URL");
            }
            this.base = base.endsWith("/") ? base : base + "/";
            this.key = key;
        }
    }

    private final Activity activity;
    private final Runnable reload;
    private volatile Connection connection;

    FeedSettings(Activity activity, Runnable reload) {
        this.activity = activity;
        this.reload = reload;
    }

    Connection current() {
        return connection;
    }

    @JavascriptInterface
    public boolean usingSubscription() {
        return connection != null;
    }

    @JavascriptInterface
    public void configure() {
        activity.runOnUiThread(() -> {
            if (connection != null) {
                new AlertDialog.Builder(activity)
                        .setTitle("Global Datafeeds")
                        .setMessage("Disconnect this session and return to the free NSE feed?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Use NSE", (dialog, which) -> {
                            connection = null;
                            reload.run();
                        }).show();
                return;
            }

            int inset = Math.round(22 * activity.getResources().getDisplayMetrics().density);
            LinearLayout fields = new LinearLayout(activity);
            fields.setOrientation(LinearLayout.VERTICAL);
            fields.setPadding(inset, inset / 2, inset, 0);
            EditText endpoint = new EditText(activity);
            endpoint.setHint("HTTPS base URL");
            endpoint.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            fields.addView(endpoint);
            EditText secret = new EditText(activity);
            secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            secret.setImportantForAutofill(EditText.IMPORTANT_FOR_AUTOFILL_NO);
            secret.setSaveEnabled(false);
            secret.setHint("Access key");
            fields.addView(secret);
            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setTitle("Connect Global Datafeeds")
                    .setMessage("Enter the REST endpoint and key from your subscription. The app sends the key to this URL and keeps it for this session only.")
                    .setView(fields)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Connect", null)
                    .show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String key = secret.getText().toString().trim();
                if (key.isEmpty()) {
                    secret.setError("Enter your access key.");
                    return;
                }
                try {
                    connection = new Connection(endpoint.getText().toString().trim(), key);
                    dialog.dismiss();
                    reload.run();
                } catch (URISyntaxException invalid) {
                    endpoint.setError("Enter the provider's HTTPS base URL.");
                }
            });
        });
    }
}

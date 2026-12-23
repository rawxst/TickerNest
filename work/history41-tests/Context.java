package android.content;

public final class Context {
    public static final int MODE_PRIVATE = 0;
    public final SharedPreferences preferences = new SharedPreferences();
    public Context getApplicationContext() { return this; }
    public SharedPreferences getSharedPreferences(String key, int mode) {
        if (mode != MODE_PRIVATE) throw new AssertionError("Private cache required");
        return preferences;
    }
}

package android.content;

import java.util.HashMap;
import java.util.Map;

/** In-memory test double for just the Android preferences calls used by HistoryCache. */
public final class SharedPreferences {
    private final Map<String,Object> values = new HashMap<>();
    public Map<String,?> getAll() { return new HashMap<>(values); }
    public String getString(String key, String fallback) { return (String)values.getOrDefault(key,fallback); }
    public long getLong(String key, long fallback) { return (Long)values.getOrDefault(key,fallback); }
    public Editor edit() { return new Editor(); }
    public final class Editor {
        private final Map<String,Object> next = new HashMap<>(values);
        public Editor clear() { next.clear(); return this; }
        public Editor remove(String key) { next.remove(key); return this; }
        public Editor putLong(String key, long value) { next.put(key,value); return this; }
        public Editor putString(String key, String value) { next.put(key,value); return this; }
        public void apply() { values.clear(); values.putAll(next); }
    }
}

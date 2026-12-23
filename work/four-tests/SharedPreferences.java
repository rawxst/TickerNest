package android.content;
public class SharedPreferences {
    public final java.util.Map<String,String> values=new java.util.HashMap<>();
    public String getString(String k,String def){return values.getOrDefault(k,def);}
    public boolean contains(String k){return values.containsKey(k);}
    public SharedPreferences edit(){return this;}
    public SharedPreferences putString(String k,String val){values.put(k,val);return this;}
    public void apply(){}
}

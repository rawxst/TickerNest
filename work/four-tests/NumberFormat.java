package android.icu.text;
public class NumberFormat {
    public static NumberFormat getNumberInstance(java.util.Locale l){return new NumberFormat();}
    public void setMinimumFractionDigits(int n){}
    public void setMaximumFractionDigits(int n){}
    public String format(double x){return Double.toString(x);}
}

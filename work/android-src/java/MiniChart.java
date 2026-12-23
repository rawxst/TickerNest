package app.stocktracker.india;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.text.TextUtils;
import android.view.View;
import java.util.Arrays;

/** A small price series with one point per observation, ordered oldest to newest. */
final class MiniChart extends View {
    private final float density;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint point = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path area = new Path();
    private double[] prices;
    private int gradientHeight;
    private float lastX, lastY;

    MiniChart(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.65f * density);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    void bind(double[] values, int color, String accessibility) {
        setContentDescription(accessibility);
        setImportantForAccessibility(TextUtils.isEmpty(accessibility)
                ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (values != null && values.length < 2) values = null;
        boolean changed = !Arrays.equals(prices, values);
        if (!changed && stroke.getColor() == color) return;
        // A row can be recycled or its caller can reuse a price buffer between quotes.
        if (changed) prices = values == null ? null : values.clone();
        if (stroke.getColor() != color) {
            stroke.setColor(color);
            point.setColor(color);
            gradientHeight = 0;
        }
        rebuild();
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(Math.round(65 * density),widthSpec),
                resolveSize(Math.round(34 * density),heightSpec));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        rebuild();
    }

    private void rebuild() {
        line.rewind();
        area.rewind();
        float inset = 3.5f * density;
        float width = getWidth() - 2 * inset;
        float height = getHeight() - 2 * inset;
        if (prices == null || width <= 0 || height <= 0) return;
        double min = prices[0], max = prices[0];
        for (double value : prices) {
            if (!Double.isFinite(value) || value <= 0) return;
            min = Math.min(min,value);
            max = Math.max(max,value);
        }
        for (int i = 0; i < prices.length; i++) {
            lastX = inset + width * i / (prices.length - 1);
            lastY = min == max ? getHeight() / 2f
                    : inset + height * (float)((max - prices[i]) / (max - min));
            if (i == 0) line.moveTo(lastX,lastY);
            else line.lineTo(lastX,lastY);
        }
        area.set(line);
        area.lineTo(lastX,getHeight());
        area.lineTo(inset,getHeight());
        area.close();
        if (gradientHeight != getHeight()) {
            gradientHeight = getHeight();
            int rgb = stroke.getColor() & 0x00FFFFFF;
            fill.setShader(new LinearGradient(0,inset,0,gradientHeight,
                    rgb | 0x3A000000,rgb,Shader.TileMode.CLAMP));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (line.isEmpty()) return;
        canvas.drawPath(area,fill);
        canvas.drawPath(line,stroke);
        canvas.drawCircle(lastX,lastY,2.25f * density,point);
    }
}

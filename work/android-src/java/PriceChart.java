package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.icu.text.NumberFormat;
import android.icu.util.ULocale;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import org.json.JSONArray;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class PriceChart extends View {
    private final int GRID = Ui.LINE;
    private final int LABEL = Ui.MUTED;
    private final int INK = Ui.INK;
    private final int peerColor;
    private static final long REVEAL_MS = 340;
    private static final long SHIMMER_MS = 1450;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter CLOCK = dateFormat("HH:mm");
    private static final DateTimeFormatter DATE = dateFormat("d MMM");
    private static final DateTimeFormatter MONTH = dateFormat("MMM yy");
    private static final DateTimeFormatter DETAIL_DATE = dateFormat("d MMM yyyy");
    private static final DateTimeFormatter DETAIL_TIME = dateFormat("d MMM, HH:mm 'IST'");
    private static final float[] SKELETON = {
        .72f, .62f, .67f, .47f, .54f, .49f, .57f, .40f, .43f, .30f, .35f, .21f, .25f
    };

    private final float density;
    private final int touchSlop;
    private final RectF plot = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path peerLine = new Path();
    private final Path area = new Path();
    private final Path skeletonLine = new Path();
    private final Path skeletonArea = new Path();
    private final Matrix shimmerPosition = new Matrix();
    private final DashPathEffect gridDashes;
    private final DashPathEffect guideDashes;
    private final NumberFormat valueFormat = NumberFormat.getNumberInstance(ULocale.forLanguageTag("en-IN"));
    private final NumberFormat axisFormat = NumberFormat.getNumberInstance(ULocale.forLanguageTag("en-IN"));
    private final Typeface labelTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface valueTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private ChartSeries series = ChartSeries.EMPTY;
    private Scale scale;
    private String range = "1D";
    private boolean indexOnly;
    private int lineColor = Ui.AMBER;
    private int selected = -1;
    private boolean inspecting;
    private boolean dragged;
    private boolean loading;
    private long revealStart;
    private long loadingStart;
    private float downX;
    private float downY;
    private String message = "Price history is unavailable for this period.";
    private String selectedPrice = "";
    private String selectedExtra = "";
    private String selectedWhen = "";

    private float[] pointX = new float[0];
    private float[] pointY = new float[0];
    private float[] axisY = new float[0];
    private String[] axisLabels = new String[0];
    private int[] timePositions = new int[0];
    private String[] timeLabels = new String[0];
    private LinearGradient fillGradient;
    private LinearGradient shimmer;

    public PriceChart(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        gridDashes = new DashPathEffect(new float[] {dp(3), dp(4)}, 0);
        guideDashes = new DashPathEffect(new float[] {dp(4), dp(4)}, 0);
        valueFormat.setMinimumFractionDigits(2);
        valueFormat.setMaximumFractionDigits(2);
        setBackgroundColor(Ui.SURFACE);
        peerColor = Theme.dark(context) ? 0xff84C5FF : 0xff2465A1;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(message);
    }

    int comparisonColor() { return peerColor; }

    void setSeries(ChartSeries incoming, String range, boolean isIndex, int lineColor) {
        if (incoming.size() == 0) {
            clear(null);
            return;
        }
        String nextRange = range == null ? "1D" : range;
        long inspectedTime = inspecting && selected >= 0 ? series.times[selected] : Long.MIN_VALUE;
        loading = false;
        this.series = incoming;
        this.range = nextRange;
        this.indexOnly = isIndex;
        this.lineColor = lineColor;
        selected = incoming.size() - 1;
        if (inspectedTime != Long.MIN_VALUE) {
            for (int i = 0; i < incoming.size(); i++) {
                if (incoming.times[i] == inspectedTime) {
                    selected = i;
                    break;
                }
            }
        }
        revealStart = ValueAnimator.areAnimatorsEnabled() ? SystemClock.uptimeMillis() : 0;
        setFocusable(true);
        setClickable(true);
        updateSelectionText();
        rebuild();
        invalidate();
    }

    public void setLoading() {
        if (loading) return;
        loading = true;
        loadingStart = SystemClock.uptimeMillis();
        resetSeries("Loading price history");
    }

    public void clear(String message) {
        loading = false;
        this.message = message == null || message.trim().isEmpty()
            ? "Price history is unavailable for this period." : message;
        resetSeries(this.message);
    }

    private void resetSeries(String description) {
        series = ChartSeries.EMPTY;
        selected = -1;
        inspecting = false;
        revealStart = 0;
        setFocusable(false);
        setClickable(false);
        setContentDescription(description);
        if (Build.VERSION.SDK_INT >= 30) setStateDescription(null);
        rebuild();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(Math.round(dp(330)) + getPaddingLeft() + getPaddingRight(), widthSpec),
            resolveSize(Math.round(dp(235)) + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    @Override
    protected void onSizeChanged(int width, int height, int previousWidth, int previousHeight) {
        super.onSizeChanged(width, height, previousWidth, previousHeight);
        rebuild();
    }

    private void rebuild() {
        float left = getPaddingLeft() + dp(4);
        float top = getPaddingTop() + dp(13);
        float right = getWidth() - getPaddingRight() - dp(5);
        float bottom = getHeight() - getPaddingBottom() - dp(31);
        plot.set(left, top, right - dp(55), bottom);
        if (plot.isEmpty()) return;
        if (series.size() == 0) {
            rebuildSkeleton();
            return;
        }

        scale = scaleFor(series);
        axisFormat.setMaximumFractionDigits(scale.step >= 1 && Math.rint(scale.step) == scale.step ? 0 : 2);
        axisY = new float[scale.count];
        axisLabels = new String[scale.count];
        configureText(dp(10.5f), LABEL, labelTypeface, Paint.Align.RIGHT);
        float labelWidth = 0;
        for (int i = 0; i < scale.count; i++) {
            String value = axisFormat.format(scale.min + i * scale.step);
            axisLabels[i] = series.peer != null ? value + "%" : (indexOnly ? "" : "₹") + value;
            labelWidth = Math.max(labelWidth, text.measureText(axisLabels[i]));
        }
        plot.right = Math.max(left + dp(30), right - labelWidth - dp(10));
        for (int i = 0; i < scale.count; i++) {
            axisY[i] = bottom - i * plot.height() / (scale.count - 1);
        }

        int size = series.size();
        pointX = new float[size];
        pointY = new float[size];
        line.rewind();
        peerLine.rewind();
        for (int i = 0; i < size; i++) {
            pointX[i] = size == 1 ? plot.centerX() : left + plot.width() * i / (size - 1);
            if (series.open != null) pointX[i] = left + plot.width() * (i + .5f) / size;
            pointY[i] = ordinate(series.prices[i]);
            if (i == 0) line.moveTo(pointX[i], pointY[i]);
            else line.lineTo(pointX[i], pointY[i]);
            if (series.peer != null) {
                if (i == 0) peerLine.moveTo(pointX[i], ordinate(series.peer[i]));
                else peerLine.lineTo(pointX[i], ordinate(series.peer[i]));
            }
        }
        area.set(line);
        area.lineTo(pointX[size - 1], bottom);
        area.lineTo(pointX[0], bottom);
        area.close();
        fillGradient = new LinearGradient(0, top, 0, bottom,
            withOpacity(lineColor, 35), withOpacity(lineColor, 3), Shader.TileMode.CLAMP);

        int tickCount = Math.min(size, Math.min(7, Math.max(2, (int)(plot.width() / dp(68)) + 1)));
        timePositions = new int[tickCount];
        timeLabels = new String[tickCount];
        DateTimeFormatter formatter = "1D".equals(range) ? CLOCK : "1Y".equals(range) ? MONTH : DATE;
        for (int i = 0; i < tickCount; i++) {
            int position = tickCount == 1 ? 0 : Math.round(i * (size - 1f) / (tickCount - 1));
            timePositions[i] = position;
            timeLabels[i] = formatter.format(Instant.ofEpochMilli(series.times[position]));
        }
    }

    private float ordinate(double price) {
        return plot.bottom - plot.height() * (float)((price - scale.min) / scale.span());
    }

    private void rebuildSkeleton() {
        skeletonLine.rewind();
        for (int i = 0; i < SKELETON.length; i++) {
            float x = plot.left + i * plot.width() / (SKELETON.length - 1);
            float y = plot.top + SKELETON[i] * plot.height();
            if (i == 0) skeletonLine.moveTo(x, y);
            else skeletonLine.lineTo(x, y);
        }
        skeletonArea.set(skeletonLine);
        skeletonArea.lineTo(plot.right, plot.bottom);
        skeletonArea.lineTo(plot.left, plot.bottom);
        skeletonArea.close();
        shimmer = new LinearGradient(0, 0, dp(125), 0,
            new int[] {GRID, Ui.SURFACE, GRID}, null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (plot.isEmpty()) return;
        if (loading) {
            drawLoading(canvas);
        } else if (series.size() == 0) {
            drawEmpty(canvas);
        } else {
            drawAxes(canvas);
            drawSeries(canvas);
            if (inspecting && selected >= 0) drawSelection(canvas);
        }
    }

    private void drawLoading(Canvas canvas) {
        stroke(GRID, dp(1), gridDashes);
        for (int i = 0; i <= 4; i++) {
            float y = plot.top + i * plot.height() / 4;
            canvas.drawLine(plot.left, y, plot.right, y, paint);
        }
        fill(Ui.PAPER);
        canvas.drawPath(skeletonArea, paint);
        stroke(GRID, dp(2.5f), null);
        if (ValueAnimator.areAnimatorsEnabled() && isShown()) {
            float phase = ((SystemClock.uptimeMillis() - loadingStart) % SHIMMER_MS) / (float) SHIMMER_MS;
            shimmerPosition.setTranslate(plot.left - dp(125) + phase * (plot.width() + dp(125)), 0);
            shimmer.setLocalMatrix(shimmerPosition);
            paint.setShader(shimmer);
            postInvalidateOnAnimation();
        }
        canvas.drawPath(skeletonLine, paint);
        paint.setShader(null);
    }

    private void drawEmpty(Canvas canvas) {
        configureText(dp(13), LABEL, labelTypeface, Paint.Align.LEFT);
        int width = Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight() - Math.round(dp(24)));
        StaticLayout layout = StaticLayout.Builder.obtain(message, 0, message.length(), text, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
        canvas.save();
        canvas.translate(getPaddingLeft() + dp(12), (getHeight() - layout.getHeight()) / 2f);
        layout.draw(canvas);
        canvas.restore();
    }

    private void drawAxes(Canvas canvas) {
        float labelRight = getWidth() - getPaddingRight() - dp(4);
        configureText(dp(10.5f), LABEL, labelTypeface, Paint.Align.RIGHT);
        for (int i = 0; i < axisY.length; i++) {
            stroke(GRID, dp(1), i == 0 ? null : gridDashes);
            canvas.drawLine(plot.left, axisY[i], plot.right, axisY[i], paint);
            canvas.drawText(axisLabels[i], labelRight, axisY[i] + dp(3.5f), text);
        }
        for (int i = 0; i < timeLabels.length; i++) {
            Paint.Align alignment = Paint.Align.CENTER;
            if (timeLabels.length > 1) {
                if (i == 0) alignment = Paint.Align.LEFT;
                else if (i == timeLabels.length - 1) alignment = Paint.Align.RIGHT;
            }
            text.setTextAlign(alignment);
            float x = pointX[timePositions[i]];
            if (alignment == Paint.Align.LEFT) x = plot.left;
            if (alignment == Paint.Align.RIGHT) x = plot.right;
            canvas.drawText(timeLabels[i], x, plot.bottom + dp(21), text);
        }
    }

    private void drawSeries(Canvas canvas) {
        int last = series.size() - 1;
        float fraction = 1;
        if (revealStart != 0 && !inspecting && ValueAnimator.areAnimatorsEnabled()) {
            float progress = Math.min(1, (SystemClock.uptimeMillis() - revealStart) / (float) REVEAL_MS);
            float rest = 1 - progress;
            fraction = 1 - rest * rest * rest;
        }
        if (fraction < 1) {
            canvas.save();
            canvas.clipRect(0, 0, plot.left + fraction * plot.width(), getHeight());
            postInvalidateOnAnimation();
        }
        if (series.open != null) {
            drawCandles(canvas);
            if (fraction < 1) canvas.restore();
            return;
        }
        if (series.peer == null) {
            fill(lineColor);
            paint.setShader(fillGradient);
            canvas.drawPath(area, paint);
        } else {
            stroke(peerColor, dp(2), null);
            canvas.drawPath(peerLine, paint);
            fill(peerColor);
            canvas.drawCircle(pointX[last], ordinate(series.peer[last]), dp(3.3f), paint);
        }
        stroke(lineColor, dp(2.2f), null);
        canvas.drawPath(line, paint);
        fill(withOpacity(lineColor, 31));
        canvas.drawCircle(pointX[last], pointY[last], dp(7), paint);
        fill(lineColor);
        canvas.drawCircle(pointX[last], pointY[last], dp(3.3f), paint);
        if (fraction < 1) canvas.restore();
    }

    private void drawCandles(Canvas canvas) {
        float spacing = plot.width() / series.size();
        float halfWidth = Math.max(.5f, Math.min(dp(9), spacing * .31f));
        for (int i=0; i<series.size(); i++) {
            int color = series.prices[i] >= series.open[i] ? Ui.UP : Ui.DOWN;
            float x = pointX[i];
            float y = ordinate(series.open[i]);
            stroke(color, Math.min(dp(1.3f), Math.max(1,spacing * .24f)), null);
            canvas.drawLine(x, ordinate(series.high[i]), x, ordinate(series.low[i]), paint);
            fill(color);
            float top = Math.min(y,pointY[i]);
            float bottom = Math.max(top+1,Math.max(y,pointY[i]));
            canvas.drawRect(x-halfWidth,top,x+halfWidth,bottom,paint);
        }
    }

    private void drawSelection(Canvas canvas) {
        float x = pointX[selected];
        float y = pointY[selected];
        stroke(Ui.MUTED, dp(1), guideDashes);
        canvas.drawLine(x, plot.top, x, plot.bottom, paint);
        canvas.drawLine(plot.left, y, plot.right, y, paint);
        fill(lineColor);
        canvas.drawCircle(x, y, dp(5.5f), paint);
        fill(Ui.SURFACE);
        canvas.drawCircle(x, y, dp(3.3f), paint);
        if (series.peer != null) {
            fill(peerColor);
            canvas.drawCircle(x, ordinate(series.peer[selected]), dp(5), paint);
        }

        configureText(dp(12.5f), INK, valueTypeface, Paint.Align.LEFT);
        float width = Math.max(text.measureText(selectedPrice), text.measureText(selectedExtra));
        configureText(dp(10.5f), LABEL, labelTypeface, Paint.Align.LEFT);
        width = Math.max(width, text.measureText(selectedWhen)) + dp(20);
        boolean multiline = !selectedExtra.isEmpty();
        float tooltipHeight = multiline ? dp(60) : dp(42);
        width = Math.min(width,getWidth()-dp(6));
        float minX = getPaddingLeft() + dp(2);
        float maxX = getWidth() - getPaddingRight() - width - dp(3);
        float tooltipX = x + dp(11) > maxX ? x - width - dp(11) : x + dp(11);
        tooltipX = Math.max(minX, Math.min(tooltipX, maxX));
        float tooltipY = y - tooltipHeight - dp(10);
        if (tooltipY < getPaddingTop()) tooltipY = y + dp(10);
        tooltipY = Math.min(tooltipY, getHeight() - getPaddingBottom() - tooltipHeight);
        float corner = dp(8);

        fill(0x16112143);
        canvas.drawRoundRect(tooltipX, tooltipY + dp(2), tooltipX + width, tooltipY + tooltipHeight + dp(2), corner, corner, paint);
        fill(Ui.SURFACE);
        canvas.drawRoundRect(tooltipX, tooltipY, tooltipX + width, tooltipY + tooltipHeight, corner, corner, paint);
        stroke(GRID, dp(1), null);
        canvas.drawRoundRect(tooltipX, tooltipY, tooltipX + width, tooltipY + tooltipHeight, corner, corner, paint);
        configureText(dp(12.5f), series.peer != null ? lineColor : INK, valueTypeface, Paint.Align.LEFT);
        drawInfo(canvas, selectedPrice, tooltipX + dp(10), tooltipY + dp(17), width - dp(20));
        if (multiline) {
            if (series.peer != null) text.setColor(peerColor);
            drawInfo(canvas, selectedExtra, tooltipX + dp(10), tooltipY + dp(34), width - dp(20));
        }
        configureText(dp(10.5f), LABEL, labelTypeface, Paint.Align.LEFT);
        canvas.drawText(selectedWhen, tooltipX + dp(10), tooltipY + (multiline ? dp(50) : dp(32)), text);
    }

    private void drawInfo(Canvas canvas, String value, float x, float y, float maxWidth) {
        float width = text.measureText(value);
        if (width > maxWidth) text.setTextScaleX(maxWidth/width);
        canvas.drawText(value,x,y,text);
        text.setTextScaleX(1);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (series.size() == 0 || plot.isEmpty() || !isEnabled()) return super.onTouchEvent(event);
        float x = event.getX();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = event.getY();
                dragged = false;
                inspectAt(x);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragged && Math.abs(x - downX) > touchSlop
                    && Math.abs(x - downX) > Math.abs(event.getY() - downY)) {
                    dragged = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                inspectAt(x);
                return true;
            case MotionEvent.ACTION_UP:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!dragged) performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                inspecting = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void inspectAt(float x) {
        int point = Math.round((series.size() - 1) * (x - plot.left) / plot.width());
        if (series.open != null) point = (int) Math.floor(series.size() * (x - plot.left) / plot.width());
        inspect(point);
    }

    private void inspect(int index) {
        int clamped = Math.min(series.size() - 1, Math.max(0, index));
        boolean changed = clamped != selected;
        selected = clamped;
        inspecting = true;
        revealStart = 0;
        if (changed) updateSelectionText();
        invalidate();
    }

    private void updateSelectionText() {
        Instant instant = Instant.ofEpochMilli(series.times[selected]);
        String price = valueFormat.format(series.prices[selected]);
        selectedPrice = indexOnly ? price + " pts" : "₹" + price;
        selectedExtra = "";
        selectedWhen = ("1D".equals(range) ? DETAIL_TIME : DETAIL_DATE).format(instant);
        String description = "Price history, " + range;
        if (series.open != null) {
            description = "Candlesticks, " + range;
            selectedPrice = "O " + valueFormat.format(series.open[selected]) + "   H " + valueFormat.format(series.high[selected]);
            selectedExtra = "L " + valueFormat.format(series.low[selected]) + "   C " + price;
        } else if (series.peer != null) {
            description = "Historical change, " + range;
            selectedPrice = series.symbol + "   " + price + "%";
            selectedExtra = series.peerSymbol + "   " + valueFormat.format(series.peer[selected]) + "%";
        }
        String state = selectedPrice + (selectedExtra.isEmpty() ? "" : ", " + selectedExtra) + ", " + selectedWhen;
        if (Build.VERSION.SDK_INT >= 30) {
            setContentDescription(description);
            setStateDescription(state);
        } else {
            setContentDescription(description + ", " + state);
        }
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        if (series.size() == 0) return;
        inspecting = focused;
        invalidate();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (series.size() > 0) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT: inspect(selected - 1); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: inspect(selected + 1); return true;
                case KeyEvent.KEYCODE_MOVE_HOME: inspect(0); return true;
                case KeyEvent.KEYCODE_MOVE_END: inspect(series.size() - 1); return true;
                case KeyEvent.KEYCODE_ESCAPE:
                    inspecting = false;
                    invalidate();
                    return true;
                default: break;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (series.size() < 2) return;
        info.setClassName(SeekBar.class.getName());
        info.setScrollable(true);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 1, series.size(), selected + 1));
        if (selected > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (selected < series.size() - 1) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (series.size() > 1) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && selected < series.size() - 1) {
                inspect(selected + 1);
                return true;
            }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && selected > 0) {
                inspect(selected - 1);
                return true;
            }
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId() && arguments != null
                && arguments.containsKey(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)) {
                inspect(Math.round(arguments.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)) - 1);
                return true;
            }
        }
        return super.performAccessibilityAction(action, arguments);
    }

    private void fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setShader(null);
        paint.setPathEffect(null);
    }

    private void stroke(int color, float width, DashPathEffect dashes) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setShader(null);
        paint.setStrokeWidth(width);
        paint.setPathEffect(dashes);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    private void configureText(float size, int color, Typeface typeface, Paint.Align align) {
        text.setTextSize(size);
        text.setColor(color);
        text.setTypeface(typeface);
        text.setTextAlign(align);
    }

    private float dp(float value) {
        return value * density;
    }

    private static int withOpacity(int color, int alpha) {
        return (color & 0x00ffffff) | (alpha << 24);
    }

    private static DateTimeFormatter dateFormat(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(INDIA);
    }

    private static Scale scaleFor(ChartSeries series) {
        double min = series.min;
        double max = series.max;
        double range = max - min;
        double padding = range == 0 ? Math.max(min * .005, .02) : range * .11;
        double estimated = Math.max(.01, (range + padding * 2) / 4);
        double power = Math.pow(10, Math.floor(Math.log10(estimated)));
        double step = power * 10;
        for (double multiplier : new double[] {1, 2, 2.5, 5, 10}) {
            if (power * multiplier >= estimated) {
                step = power * multiplier;
                break;
            }
        }
        double floor = Math.floor((min - padding) / step) * step;
        if (series.peer == null) floor = Math.max(0, floor);
        int count = Math.max(2, (int) Math.ceil((max + padding - floor) / step) + 1);
        return new Scale(floor, step, count);
    }

    private static final class Scale {
        final double min;
        final double step;
        final int count;

        Scale(double min, double step, int count) {
            this.min = min;
            this.step = step;
            this.count = count;
        }

        double span() {
            return (count - 1) * step;
        }
    }

    public static View spark(Context context, JSONArray points, int color, boolean reveal) {
        SparkView spark=new SparkView(context, ChartSeries.parse(points, false), color);
        spark.reveal=reveal;
        return spark;
    }

    private static final class SparkView extends View {
        private final float density;
        private final ChartSeries series;
        private final int color;
        private final Path line = new Path();
        private final Path area = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private LinearGradient glow;
        private float lastY;
        private boolean reveal;
        private float progress=1f;
        private android.animation.ValueAnimator sweep;

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if(!reveal || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
            reveal=false;
            progress=0;
            sweep=android.animation.ValueAnimator.ofFloat(0f,1f);
            sweep.setDuration(380);
            sweep.setInterpolator(Ui.EASE);
            sweep.addUpdateListener(v->{ progress=(float)v.getAnimatedValue(); invalidate(); });
            sweep.start();
        }

        @Override protected void onDetachedFromWindow() {
            if(sweep!=null) sweep.cancel();
            sweep=null;
            progress=1;
            super.onDetachedFromWindow();
        }
        private final Paint grid=new Paint(Paint.ANTI_ALIAS_FLAG);

        SparkView(Context context, ChartSeries series, int color) {
            super(context);
            this.series = series;
            this.color = color;
            density = getResources().getDisplayMetrics().density;
            grid.setStrokeWidth(density);
            grid.setColor(0x32FFFFFF);
            grid.setPathEffect(new android.graphics.DashPathEffect(new float[]{3*density,5*density},0));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(resolveSize(Math.round(70 * density), widthSpec),
                resolveSize(Math.round(32 * density), heightSpec));
        }

        @Override
        protected void onSizeChanged(int width, int height, int previousWidth, int previousHeight) {
            super.onSizeChanged(width, height, previousWidth, previousHeight);
            if (series.size() < 2) return;
            float left = 0;
            float right = width-14*density;
            float top = 9 * density;
            float bottom = height - 10 * density;
            glow = new LinearGradient(0,0,0,height,withOpacity(color,64),
                withOpacity(color,0),Shader.TileMode.CLAMP);
            double span = series.max - series.min;
            line.rewind();
            for (int i = 0; i < series.size(); i++) {
                float x = left + (right - left) * i / (series.size() - 1);
                float y = span == 0 ? height / 2f : bottom - (bottom - top) * (float)((series.prices[i] - series.min) / span);
                if (i == 0) line.moveTo(x, y);
                else line.lineTo(x, y);
                lastY=y;
            }
            area.set(line);
            area.lineTo(right, height);
            area.lineTo(left, height);
            area.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (series.size() < 2) return;
            canvas.drawLine(0,lastY,getWidth(),lastY,grid);
            canvas.save();
            if(progress<1f) canvas.clipRect(0,0,getWidth()*progress,getHeight());
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(glow);
            canvas.drawPath(area, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color);
            paint.setStrokeWidth(1.85f * density);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawPath(line, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withOpacity(color,55));
            canvas.drawCircle(getWidth()-14*density,lastY,7*density,paint);
            paint.setColor(color);
            canvas.drawCircle(getWidth()-14*density,lastY,3.4f*density,paint);
            canvas.restore();
        }
    }
}

package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.LinearInterpolator;
import android.widget.ToggleButton;

/** Watchlist toggle with a 48 dp touch target and a brief burst on save. */
public final class FavoriteStar extends View {
    private final int gold;
    private final float density;
    private Drawable outline;
    private Drawable filled;
    private final String stockDisplayName;
    private final Runnable onToggle;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path sparkle = new Path();
    private boolean saved;
    private float progress = 1f;
    private ValueAnimator motion;

    public FavoriteStar(Context context, String stockDisplayName, boolean initialSaved, Runnable onToggle) {
        super(context);
        this.stockDisplayName = stockDisplayName;
        this.onToggle = onToggle;
        saved = initialSaved;
        gold=Theme.dark(context) ? Ui.AMBER : 0xFFBB7008;
        density = getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        updateDescription();
    }

    private Drawable icon(int resource, int color) {
        Drawable image = getContext().getDrawable(resource).mutate();
        image.setTint(color);
        image.setBounds(-11, -11, 11, 11);
        return image;
    }

    public boolean isSaved() {
        return saved;
    }

    private void updateDescription() {
        setContentDescription(saved
                ? "Remove " + stockDisplayName + " from watchlist"
                : "Add " + stockDisplayName + " to watchlist");
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int target = (int) Math.ceil(48 * density);
        setMeasuredDimension(resolveSize(Math.max(target, getSuggestedMinimumWidth()), widthMeasureSpec),
                resolveSize(Math.max(target, getSuggestedMinimumHeight()), heightMeasureSpec));
    }

    @Override
    public boolean performClick() {
        if (!isEnabled()) return false;
        saved = !saved;
        updateDescription();
        int haptic = HapticFeedbackConstants.CLOCK_TICK;
        if (Build.VERSION.SDK_INT >= 34) {
            haptic = saved ? HapticFeedbackConstants.TOGGLE_ON : HapticFeedbackConstants.TOGGLE_OFF;
        }
        performHapticFeedback(haptic);
        startMotion();
        onToggle.run();
        super.performClick();
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(ToggleButton.class.getName());
        info.setCheckable(true);
        info.setChecked(saved);
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    private void startMotion() {
        stopMotion();
        if (!isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled()) {
            invalidate();
            return;
        }
        progress = 0;
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setInterpolator(new LinearInterpolator());
        motion.setDuration(saved ? 295 : 165);
        motion.addUpdateListener(animation -> {
            progress = animation.getAnimatedFraction();
            invalidate();
        });
        motion.start();
    }

    private void stopMotion() {
        if (motion != null) {
            motion.cancel();
            motion = null;
        }
        progress = 1f;
    }

    @Override
    protected void onDetachedFromWindow() {
        stopMotion();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        canvas.scale(density, density);
        if (!isEnabled()) {
            canvas.saveLayerAlpha(-24, -24, 24, 24, 145);
        }

        if (isFocused()) circle(canvas, 20, Ui.ACCENT, Paint.Style.STROKE, 1.4f);

        canvas.save();
        float scale = contentScale();
        canvas.scale(scale, scale);
        if(isPressed()) circle(canvas,19,Ui.LIGHT,Paint.Style.FILL,0);
        if(saved && filled==null) filled=icon(R.drawable.ic_star_on,gold);
        if(!saved && outline==null) outline=icon(R.drawable.ic_star,Ui.MUTED);
        if(saved && progress<1) canvas.rotate(-16f*(1-progress));
        (saved ? filled : outline).draw(canvas);
        canvas.restore();

        if (saved && progress < 1f) drawSparkles(canvas);
        if (!isEnabled()) canvas.restore();
        canvas.restore();
    }

    private float contentScale() {
        if (progress >= 1f) return 1f;
        if (!saved) return 1f - .18f * (float) Math.sin(Math.PI * progress);
        // The oscillation is damped so the saved star overshoots and then settles.
        return 1f - .32f * (float) (Math.exp(-4.6 * progress) * Math.cos(15 * progress));
    }

    private void circle(Canvas canvas, float radius, int color, Paint.Style style, float stroke) {
        paint.setStyle(style);
        paint.setStrokeWidth(stroke);
        paint.setColor(color);
        canvas.drawCircle(0, 0, radius, paint);
    }

    private void drawSparkles(Canvas canvas) {
        float radius = 11f + 10f * (1f - (1f - progress) * (1f - progress));
        paint.setColor(gold);
        paint.setAlpha(Math.round(245 * (1f - progress) * (1f - progress)));
        paint.setStyle(Paint.Style.FILL);
        for (int spark = 0; spark < 8; spark++) {
            double angle = Math.PI * (spark / 4.0 - .4);
            float distance = radius + (spark % 2) * 1.5f;
            float x = (float) Math.cos(angle) * distance;
            float y = (float) Math.sin(angle) * distance;
            if (spark % 3 == 0) {
                float size = 2.5f - progress;
                sparkle.rewind();
                sparkle.moveTo(x, y - size);
                sparkle.quadTo(x + .45f, y - .45f, x + size, y);
                sparkle.quadTo(x + .45f, y + .45f, x, y + size);
                sparkle.quadTo(x - .45f, y + .45f, x - size, y);
                sparkle.quadTo(x - .45f, y - .45f, x, y - size);
                sparkle.close();
                canvas.drawPath(sparkle, paint);
            } else {
                canvas.drawCircle(x, y, 1.2f - .6f * progress, paint);
            }
        }
    }
}

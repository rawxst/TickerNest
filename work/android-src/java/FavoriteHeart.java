package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ToggleButton;

/** Watchlist toggle with a 48 dp touch target and a reversible liquid fill. */
public final class FavoriteHeart extends View {
    private final int color;
    private final Path heart=new Path(), wave=new Path();
    private final ValueAnimator motion=new ValueAnimator();
    private float fill;
    private final float density;
    private final String stockDisplayName;
    private final Runnable onToggle;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean saved;

    public FavoriteHeart(Context context, String stockDisplayName, boolean initialSaved, Runnable onToggle) {
        super(context);
        this.stockDisplayName = stockDisplayName;
        this.onToggle = onToggle;
        saved = initialSaved;
        color=Theme.dark(context) ? Ui.AMBER : 0xFFB86506;
        fill=saved ? 1 : 0;
        heart.moveTo(12,21);
        heart.cubicTo(10,19.5f,2,14.4f,2,8.5f);
        heart.cubicTo(2,3,8.2f,1,12,6);
        heart.cubicTo(15.8f,1,22,3,22,8.5f);
        heart.cubicTo(22,14.4f,14,19.5f,12,21);
        heart.close();
        paint.setStrokeJoin(Paint.Join.ROUND);
        motion.setInterpolator(new android.view.animation.PathInterpolator(.32f,.02f,.2f,1));
        motion.addUpdateListener(v->{fill=(float)v.getAnimatedValue(); invalidate();});
        density = getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        updateDescription();
    }

    public boolean isSaved() {
        return saved;
    }

    private void updateDescription() {
        setContentDescription(String.format(java.util.Locale.ROOT,Words.tr(saved
                ? "Remove %s from watchlist" : "Save %s to watchlist"),stockDisplayName));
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
        motion.cancel();
        float target=saved ? 1f : 0f;
        if(!isShown() || !ValueAnimator.areAnimatorsEnabled()) {
            fill=target;
            invalidate();
            return;
        }
        motion.setFloatValues(fill,target);
        motion.setDuration(Math.max(100,(long)((saved ? 430 : 300)*Math.abs(target-fill))));
        motion.start();
    }

    @Override protected void onDetachedFromWindow() {
        motion.cancel();
        fill=saved ? 1 : 0;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(getWidth()*.5f,getHeight()*.5f);
        canvas.scale(density,density);
        if(isFocused() || isPressed()) {
            paint.setColor(isFocused() ? Ui.ACCENT : Ui.LIGHT);
            paint.setStyle(isFocused() ? Paint.Style.STROKE : Paint.Style.FILL);
            paint.setStrokeWidth(1.4f);
            canvas.drawCircle(0,0,19,paint);
        }
        float swell=(float)Math.sin(Math.PI*fill);
        float size=(isPressed() ? .91f : 1f)+swell*.12f;
        canvas.scale(size,size);
        canvas.translate(-12,-12);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        if(fill>=1) canvas.drawPath(heart,paint);
        else if(fill>0) {
            float level=22-21*fill;
            float crest=5*swell;
            wave.rewind();
            wave.moveTo(0,level);
            wave.cubicTo(8,level-crest,14,level+crest,24,level-crest*.5f);
            wave.lineTo(24,24);
            wave.lineTo(0,24);
            wave.close();
            canvas.save();
            canvas.clipPath(heart);
            canvas.drawPath(wave,paint);
            canvas.restore();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.7f);
        paint.setColor(fill>0 ? color : Ui.MUTED);
        canvas.drawPath(heart,paint);
        canvas.restore();
    }
}

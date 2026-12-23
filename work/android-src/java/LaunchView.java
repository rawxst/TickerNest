package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class LaunchView extends FrameLayout {
    private static final int NAVY = Ui.COAL;
    static final long INTRO_DURATION_MS = 640;

    private final Mark mark;
    private final TextView title;
    private final float density;
    private ValueAnimator intro;

    public LaunchView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setBackgroundColor(NAVY);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        addView(content, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        mark = new Mark(context);
        content.addView(mark, new LinearLayout.LayoutParams(dp(124), dp(124)));
        title = Ui.text(context, context.getString(R.string.app_name), 27, Color.WHITE, 700);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(-.018f);
        title.setSingleLine(true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(2);
        content.addView(title, titleParams);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            showFrame(1);
            return;
        }
        showFrame(.05f);
        intro = ValueAnimator.ofFloat(.05f, 1);
        intro.setDuration(INTRO_DURATION_MS);
        intro.setInterpolator(new LinearInterpolator());
        intro.addUpdateListener(animation -> showFrame((Float) animation.getAnimatedValue()));
        intro.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (intro != null) {
            intro.cancel();
            intro.removeAllUpdateListeners();
            intro = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return true;
    }

    private void showFrame(float frame) {
        mark.progress = frame;
        mark.invalidate();
        float label = settle(frame, .19f, .59f);
        title.setAlpha(label);
        title.setTranslationY((1 - label) * dp(8));
    }

    private int dp(float value) {
        return Math.round(value * density);
    }

    private static float settle(float frame, float delay, float duration) {
        float remaining = 1 - Math.max(0, Math.min(1, (frame - delay) / duration));
        return 1 - remaining * remaining * remaining;
    }

    private static final class Mark extends View {
        // Project the three bars of the launcher mark as rounded line solids.
        private static final float[] HEIGHTS={21,38,56};
        private final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path bar=new Path(), crease=new Path();
        private float progress=1;

        Mark(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeJoin(Paint.Join.ROUND);
            edge.setStrokeCap(Paint.Cap.ROUND);
            edge.setPathEffect(new android.graphics.CornerPathEffect(3));
        }

        @Override protected void onDraw(Canvas canvas) {
            float unit=Math.min(getWidth(),getHeight())/124f;
            canvas.save();
            canvas.translate(getWidth()*.5f,getHeight()*.5f);
            canvas.scale(unit,unit);
            for(int i=0;i<3;i++) {
                float rise=settle(progress,.07f*i,.75f);
                if(rise<=0) continue;
                float x=(i-1)*25, y=27-(i-1)*3, top=y-HEIGHTS[i]*rise;
                bar.rewind();
                bar.moveTo(x-10,top);
                bar.lineTo(x,top-5);
                bar.lineTo(x+10,top);
                bar.lineTo(x+10,y);
                bar.lineTo(x,y+5);
                bar.lineTo(x-10,y);
                bar.close();
                edge.setStrokeWidth(i==2 ? 2.4f : 1.8f);
                edge.setColor(i==2 ? Ui.AMBER : Ui.WHITE);
                edge.setAlpha(Math.round(255*rise));
                canvas.drawPath(bar,edge);
                crease.rewind();
                crease.moveTo(x-10,top);
                crease.lineTo(x,top+5);
                crease.lineTo(x+10,top);
                edge.setStrokeWidth(1.4f);
                canvas.drawPath(crease,edge);
            }
            canvas.restore();
        }
    }
}

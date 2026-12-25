package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.widget.ImageView;
import static app.stocktracker.india.Ui.*;

/** The refresh glyph contracts into a ring for the lifetime of a quote request. */
final class RefreshButton extends ImageView {
    private final String label;
    private final Paint arc=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator morph=ValueAnimator.ofFloat(0,1);
    private float progress;
    private boolean loading;
    private long started;
    private final Runnable rest=()->transition(0);

    RefreshButton(Context c,String description,Runnable action) {
        super(c);
        label=Words.tr(description);
        setContentDescription(label);
        setImageResource(R.drawable.ic_refresh);
        setColorFilter(INK);
        inset(this,12,12);
        tap(this,0,22,action);
        arc.setColor(ACCENT);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setStrokeWidth(dp(c,2));
        morph.setDuration(150);
        morph.setInterpolator(EASE);
        morph.addUpdateListener(v->{ progress=(float)v.getAnimatedValue(); invalidate(); });
    }

    void loading(boolean value) {
        if(value==loading) return;
        loading=value;
        setContentDescription(value ? Words.tr("Updating prices…") : label);
        if(value) started=SystemClock.uptimeMillis();
        animate().cancel();
        setRotation(0);
        removeCallbacks(rest);
        // Let even a cached response finish the feedback without delaying data.
        long remaining=310-(SystemClock.uptimeMillis()-started);
        if(!value && remaining>0 && isShown() && ValueAnimator.areAnimatorsEnabled()) {
            transition(1);
            postDelayed(rest,remaining);
        } else transition(value ? 1 : 0);
    }

    private void transition(float target) {
        morph.cancel();
        if(!isShown() || !ValueAnimator.areAnimatorsEnabled()) {
            progress=target;
            invalidate();
        } else {
            morph.setFloatValues(progress,target);
            morph.start();
        }
    }

    @Override protected void onDraw(Canvas c) {
        float x=getWidth()/2f, y=getHeight()/2f;
        if(progress<1) {
            c.save();
            float s=1-.75f*progress;
            c.scale(s,s,x,y);
            c.rotate(80*progress,x,y);
            super.onDraw(c);
            c.restore();
        }
        if(progress>0) {
            boolean spin=ValueAnimator.areAnimatorsEnabled() && isShown();
            float phase=spin ? (SystemClock.uptimeMillis()-started)%900/900f : 0;
            float r=dp(getContext(),9)*(.5f+.5f*progress);
            arc.setAlpha(Math.round(255*progress));
            c.drawArc(x-r,y-r,x+r,y+r,phase*360-90,240*progress,false,arc);
            if(spin && loading) postInvalidateOnAnimation();
        }
    }

    @Override protected void onDetachedFromWindow() {
        morph.cancel();
        removeCallbacks(rest);
        progress=loading ? 1 : 0;
        super.onDetachedFromWindow();
    }
}

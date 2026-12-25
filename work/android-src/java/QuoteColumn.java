package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import static app.stocktracker.india.Ui.*;

/** Placeholder and real quote share one layout. A recycled row never inherits a reveal. */
final class QuoteColumn extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator reveal=ValueAnimator.ofFloat(0,1);
    private final float radius, longBar, shortBar;
    private boolean waiting;
    private float shown=1;

    QuoteColumn(Context c) {
        super(c);
        setOrientation(VERTICAL);
        radius=dp(c,5);
        longBar=dp(c,72);
        shortBar=dp(c,44);
        reveal.setDuration(255);
        reveal.setInterpolator(EASE);
        reveal.addUpdateListener(v->{shown=(float)v.getAnimatedValue(); invalidate();});
    }

    void bind(boolean loading,boolean same,boolean received) {
        if(same && loading==waiting) return;
        reveal.cancel();
        boolean handoff=waiting && same && received && ValueAnimator.areAnimatorsEnabled();
        waiting=loading;
        shown=loading || handoff ? 0 : 1;
        if(handoff) reveal.start();
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas c) {
        if(shown<1 && getChildCount()==3) {
            boolean shimmer=waiting && isShown() && ValueAnimator.areAnimatorsEnabled();
            float light=shimmer ? .80f+.18f*(float)Math.sin(SystemClock.uptimeMillis()*.005) : 1;
            paint.setColor(Ui.LINE);
            paint.setAlpha(Math.round(255*(1-shown)*light));
            bar(c,getChildAt(0),longBar);
            bar(c,getChildAt(2),shortBar);
            if(shimmer) postInvalidateOnAnimation();
        }
        if(shown>=1) super.dispatchDraw(c);
        else if(shown>0) {
            c.saveLayerAlpha(0,0,getWidth(),getHeight(),Math.round(shown*255));
            c.translate(0,radius*(1-shown));
            super.dispatchDraw(c);
            c.restore();
        }
    }

    private void bar(Canvas c,View child,float width) {
        float h=child.getHeight()*.64f, y=child.getTop()+child.getHeight()*.18f;
        c.drawRoundRect(Math.max(0,getWidth()-width),y,getWidth(),y+h,radius,radius,paint);
    }
}

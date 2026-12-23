package app.stocktracker.india;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;

/** One clock moves the marker, the selected glyph and both cached pages. */
final class TabBar extends LinearLayout {
    static final class Pane extends LinearLayout {
        private boolean leaving;
        Pane(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }
        void leaving(boolean on) {
            leaving=on;
            setImportantForAccessibility(on ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            setDescendantFocusability(on ? FOCUS_BLOCK_DESCENDANTS : FOCUS_AFTER_DESCENDANTS);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            return !leaving && super.dispatchTouchEvent(event);
        }
    }

    private final Paint marker=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator motion=ValueAnimator.ofFloat(0f,1f);
    private final int radius;
    private View target, icon, page;
    private Pane previous;
    private float startX, fraction=1, offset, incomingX;

    TabBar(Context c) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        radius=Ui.dp(c,2);
        marker.setColor(Ui.ACCENT);
        motion.setDuration(310);
        motion.setInterpolator(new PathInterpolator(.22f,.12f,.16f,1f));
        motion.addUpdateListener(v -> frame((float)v.getAnimatedValue()));
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                frame(1);
                if(previous!=null) {
                    previous.setVisibility(INVISIBLE);
                    previous.setTranslationX(0);
                    previous.leaving(false);
                }
                page=previous=null;
            }
        });
    }

    private static float center(View v) { return v.getLeft()+v.getWidth()*.5f; }

    private float position() { return startX+(center(target)-startX)*fraction; }

    private void frame(float t) {
        fraction=t;
        // Adjacent opaque surfaces share one edge. No full-screen blending,
        // transient bitmaps or competing animation clocks are needed.
        if(page!=null) {
            float x=Math.round(incomingX*(1-t));
            page.setTranslationX(x);
            if(previous!=null) previous.setTranslationX(x-offset);
            float scale=1f-.14f*(1-t);
            icon.setScaleX(scale);
            icon.setScaleY(scale);
        }
        invalidate();
    }

    void select(View item,View glyph,View incoming,Pane outgoing,boolean animate) {
        boolean moving=animate && target!=null && target!=item && item.getWidth()>0
                && isShown() && ValueAnimator.areAnimatorsEnabled();
        float from=moving ? position() : 0;
        float direction=moving ? Math.signum(center(item)-center(target)) : 0;
        boolean reverse=moving && incoming==previous;
        float x=incoming.getTranslationX();
        finishMotion();
        target=item;
        icon=glyph;
        incoming.setVisibility(VISIBLE);
        if(!moving) {
            if(outgoing!=null && outgoing!=incoming) outgoing.setVisibility(INVISIBLE);
            invalidate();
            return;
        }
        page=incoming;
        startX=from;
        offset=outgoing==null ? Ui.dp(getContext(),24)*direction : outgoing.getWidth()*direction;
        previous=outgoing;
        if(previous!=null) {
            previous.setVisibility(VISIBLE);
            previous.leaving(true);
        }
        incomingX=reverse ? x : offset;
        frame(0f);
        motion.start();
    }

    void finishMotion() {
        if(motion.isStarted()) motion.end();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(target==null || target.getWidth()==0) return;
        float x=position();
        float w=Ui.dp(getContext(),15)+Math.min(target.getWidth()*.17f,
                Math.abs(center(target)-startX)*fraction*(1-fraction));
        canvas.drawRoundRect(x-w,0,x+w,1.65f*radius,radius,radius,marker);
    }

    @Override protected void onDetachedFromWindow() {
        finishMotion();
        super.onDetachedFromWindow();
    }
}

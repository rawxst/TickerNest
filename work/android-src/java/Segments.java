package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.IntConsumer;
import static app.stocktracker.india.Ui.*;

/** Equal-width choices. Only the painted selection moves, never the tap targets. */
final class Segments extends LinearLayout {
    private final Paint slider=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int active, inactive, radius;
    private final ValueAnimator movement=ValueAnimator.ofFloat(0,1);
    private float from, position;
    private int selected;

    Segments(Context c,String[] labels,int current,boolean panel,IntConsumer action) {
        this(c,labels,current,panel,action,false);
    }

    Segments(Context c,String[] labels,int current,boolean panel,IntConsumer action,boolean immediate) {
        super(c);
        active=panel ? AMBER : INK;
        inactive=panel ? PANEL_LABEL : MUTED;
        radius=dp(c,12);
        position=selected=current;
        setWillNotDraw(false);
        if(!panel) {
            setBackground(bg(c,PAPER,16));
            inset(this,4,4);
        }
        slider.setColor(panel ? alpha(AMBER,26) : SURFACE);
        setGravity(Gravity.CENTER_VERTICAL);
        for(int i=0;i<labels.length;i++) {
            int slot=i;
            TextView item=single(text(c,labels[i],13,inactive,600));
            item.setGravity(Gravity.CENTER);
            item.setHorizontallyScrolling(false);
            item.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            tap(item,0,12,()->{
                if(immediate) select(slot);
                action.accept(slot);
            });
            add(this,item,0,42);
        }
        movement.setDuration(255);
        movement.setInterpolator(EASE);
        movement.addUpdateListener(anim->{
            position=from+(selected-from)*(float)anim.getAnimatedValue();
            invalidate();
        });
        select(current);
    }

    void select(int slot) {
        for(int i=0;i<getChildCount();i++) {
            TextView item=(TextView)getChildAt(i);
            item.setTextColor(i==slot ? active : inactive);
            item.setSelected(i==slot);
        }
        if(slot==selected) return;
        movement.cancel();
        from=position;
        selected=slot;
        if(isShown() && getWidth()>0 && ValueAnimator.areAnimatorsEnabled()) movement.start();
        else { position=slot; invalidate(); }
    }

    void available(boolean enabled) {
        for(int i=0;i<getChildCount();i++) getChildAt(i).setEnabled(enabled);
        setAlpha(enabled ? 1f : .65f);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(getChildCount()==0) return;
        float width=(getWidth()-getPaddingLeft()-getPaddingRight())/(float)getChildCount();
        float x=getPaddingLeft()+position*width;
        // Widen only in flight so both edges land exactly on the selected segment.
        float t=movement.isRunning() ? movement.getAnimatedFraction() : 1;
        float reach=Math.min(width*.12f,Math.abs(selected-from)*width*.065f)*4*t*(1-t);
        canvas.drawRoundRect(Math.max(getPaddingLeft(),x-reach),getPaddingTop(),
                Math.min(getWidth()-getPaddingRight(),x+width+reach),
                getHeight()-getPaddingBottom(),radius,radius,slider);
    }

    @Override protected void onDetachedFromWindow() {
        movement.cancel();
        position=selected;
        super.onDetachedFromWindow();
    }
}

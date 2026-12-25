package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import static app.stocktracker.india.Ui.*;
import static app.stocktracker.india.Words.tr;

/** A cancelled gesture can never fire the deletion, even at animation scale zero. */
final class HoldDelete extends Button {
    private static final long HOLD_MS=1050;
    private final Paint track=new Paint(Paint.ANTI_ALIAS_FLAG);
    private long downAt;
    private boolean holding,committed;
    private final Runnable erase;
    private final Runnable complete=()->finishHold();

    static void show(Activity a,String title,String message,Runnable action) {
        if(a.isFinishing() || a.isDestroyed()) return;
        LinearLayout body=stack(a);
        inset(body,20,16);
        add(body,text(a,title,20,INK,660),FILL,AUTO);
        gap(body,8);
        add(body,text(a,message,14,MUTED,500),FILL,AUTO);
        gap(body,20);
        int theme=Theme.dark(a) ? android.R.style.Theme_Material_Dialog_Alert :
                android.R.style.Theme_Material_Light_Dialog_Alert;
        AlertDialog dialog=new AlertDialog.Builder(a,theme).setView(body).create();
        Runnable commit=()->{
            if(!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
            dialog.dismiss();
            action.run();
        };
        HoldDelete hold=new HoldDelete(a,commit);
        // Keyboard, Switch Access and TalkBack activate a standard confirmation.
        hold.setOnClickListener(v->new AlertDialog.Builder(a,theme).setTitle(title)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Delete"),(d,i)->commit.run()).show());
        add(body,hold,FILL,AUTO);
        gap(body,4);
        android.widget.TextView cancel=text(a,a.getString(android.R.string.cancel),15,INK,600);
        cancel.setGravity(Gravity.CENTER);
        tap(cancel,0,14,dialog::dismiss);
        add(body,cancel,FILL,48);
        dialog.setOnDismissListener(d->hold.stop());
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(bg(a,SURFACE,22));
    }

    private HoldDelete(Activity a,Runnable action) {
        super(a,null,android.R.attr.borderlessButtonStyle);
        erase=action;
        setText(tr("Hold to delete"));
        setTypeface(a.getResources().getFont(R.font.dm_sans));
        setTextSize(16);
        setTextColor(DOWN);
        setAllCaps(false);
        setMinHeight(dp(a,54));
        inset(this,12,12);
        setBackground(bg(a,Ui.alpha(DOWN,20),14));
        setClipToOutline(true);
        track.setColor(Ui.alpha(DOWN,48));
    }

    private void stop() {
        holding=false;
        removeCallbacks(complete);
        setPressed(false);
        invalidate();
    }

    private void finishHold() {
        if(!holding || committed || !isShown() || !hasWindowFocus()) { stop(); return; }
        committed=true;
        stop();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        erase.run();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if(committed || !isEnabled()) return false;
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN) {
            stop();
            holding=true;
            downAt=SystemClock.uptimeMillis();
            setPressed(true);
            postDelayed(complete,HOLD_MS);
            invalidate();
        } else if(action!=MotionEvent.ACTION_MOVE || e.getX()<0 || e.getX()>getWidth()
                || e.getY()<0 || e.getY()>getHeight()) stop();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        if(holding) {
            if(ValueAnimator.areAnimatorsEnabled()) {
                float portion=Math.min(1f,(SystemClock.uptimeMillis()-downAt)/(float)HOLD_MS);
                c.drawRect(0,0,getWidth()*portion,getHeight(),track);
                postInvalidateOnAnimation();
            } else c.drawColor(Ui.alpha(DOWN,36));
        }
        super.onDraw(c);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(!focus) stop();
    }
    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }
}

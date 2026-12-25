package app.stocktracker.india;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.view.View;

/** Only the lifted row rotates. Capture once so recycling cannot change its identity. */
final class StockDrag extends View.DragShadowBuilder {
    final String symbol;
    private final Bitmap snapshot;
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final int rounding, pad;
    private final boolean animated;
    private float angle, lastY=Float.NaN;

    StockDrag(View row,String ticker) {
        super(row);
        symbol=ticker;
        rounding=Ui.dp(row.getContext(),16);
        pad=Ui.dp(row.getContext(),18);
        snapshot=Bitmap.createBitmap(row.getWidth(),row.getHeight(),Bitmap.Config.ARGB_8888);
        row.draw(new Canvas(snapshot));
        animated=ValueAnimator.areAnimatorsEnabled();
        angle=animated ? -2 : 0;
    }

    @Override public void onProvideShadowMetrics(Point size, Point touch) {
        size.set(snapshot.getWidth(),snapshot.getHeight()+pad*2);
        touch.set(size.x/2,size.y/2);
    }

    @Override public void onDrawShadow(Canvas canvas) {
        int w=snapshot.getWidth(),h=snapshot.getHeight();
        canvas.save();
        canvas.translate(0,pad);
        canvas.rotate(angle,w*.5f,h*.5f);
        canvas.scale(.93f,.93f,w*.5f,h*.5f);
        brush.setColor(Ui.PAPER);
        brush.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(0,0,w,h,rounding,rounding,brush);
        brush.setColor(Ui.ACCENT);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(Math.max(1,pad/14f));
        canvas.drawRoundRect(0,0,w,h,rounding,rounding,brush);
        canvas.drawBitmap(snapshot,0,0,brush);
        canvas.restore();
    }

    void follow(View list,float y) {
        if(!animated) return;
        float delta=y-lastY;
        if(!Float.isNaN(delta) && Math.abs(delta)<pad*.28f) return;
        lastY=y;
        if(!Float.isNaN(delta)) {
            float next=delta>0 ? 2.75f : -2.75f;
            if(angle!=next) {
                angle=next;
                list.updateDragShadow(this);
            }
        }
    }
}

package app.stocktracker.india;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.widget.*;
import java.util.List;
import static app.stocktracker.india.StockBook.Order;
import static app.stocktracker.india.Ui.*;
import static app.stocktracker.india.Words.tr;

final class WatchControls {
    private final Activity a;
    private final StockBook book;
    private final Runnable redraw;
    private Order order;
    private int filter;

    WatchControls(Activity a,StockBook book,Runnable redraw) {
        this.a=a;
        this.book=book;
        this.redraw=redraw;
        try { order=Order.valueOf(Theme.preferences(a).getString("watch_sort","CUSTOM")); }
        catch(IllegalArgumentException invalid) { order=Order.CUSTOM; }
    }

    boolean canReorder() { return order==Order.CUSTOM && filter==0; }
    void resetFilter() { filter=0; }

    List<String> populate(LinearLayout container) {
        container.removeAllViews();
        LinearLayout header=row(a);
        add(container,header,FILL,AUTO);
        if(!book.saved.isEmpty() || filter!=0) {
            int up=0,down=0,flat=0;
            for(String symbol:book.saved) {
                int direction=book.direction(symbol);
                if(direction>0) up++;
                if(direction<0) down++;
                if(direction==0 && !book.stale(symbol) && Double.isFinite(book.field(symbol,"changePercent"))) flat++;
            }
            inset(header,0,8);
            choice(header,0,tr("All"),tr("All"),ACCENT);
            choice(header,1,"↑ "+up,tr("Gainers")+" "+up,UP);
            choice(header,-1,"↓ "+down,tr("Losers")+" "+down,DOWN);
            LinearLayout sort=row(a);
            sort.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            sort.setContentDescription(tr("Sort watchlist")+", "+tr(order.title));
            add(sort,icon(a,"sort",ACCENT,18),18,18);
            gap(sort,6);
            TextView title=single(text(a,order.shortTitle,14,ACCENT,650));
            title.setGravity(Gravity.END);
            add(sort,title,AUTO,AUTO);
            tap(sort,0,16,this::chooseOrder);
            add(header,sort,0,46);
            if(up+down+flat>0) {
                // Relative shares of quoted stocks, always independent of the active filter.
                LinearLayout breadth=row(a);
                breadth.setBackground(bg(a,LINE,4));
                breadth.setClipToOutline(true);
                breadth.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                int[] counts={up,flat,down}, inks={UP,MUTED,DOWN};
                for(int i=0;i<counts.length;i++) {
                    if(counts[i]==0) continue;
                    android.view.View band=new android.view.View(a);
                    band.setBackgroundColor(inks[i]);
                    breadth.addView(band,new LinearLayout.LayoutParams(0,FILL,counts[i]));
                }
                add(container,breadth,FILL,4);
                gap(container,8);
            }
        }
        return book.watchRows(order,filter);
    }

    private void choice(LinearLayout header,int value,String title,String description,int color) {
        boolean chosen=filter==value;
        TextView chip=text(a,title,14,chosen ? (value==0 ? ON_AMBER : WHITE) : color,700);
        chip.setGravity(Gravity.CENTER);
        chip.setSelected(chosen);
        chip.setContentDescription(description);
        inset(chip,11,0);
        chip.setMinWidth(dp(a,48));
        int background=chosen ? (value==0 ? AMBER : value==1 ? 0xFF007554 : 0xFFBB344B)
                : value==0 ? PAPER : (color & 0xFFFFFF) | 0x1A000000;
        tap(chip,background,12,()->{
            filter=chosen ? 0 : value;
            redraw.run();
        });
        add(header,chip,AUTO,44);
        gap(header,8);
    }

    private void chooseOrder() {
        Dialog sheet=new Dialog(a);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setCanceledOnTouchOutside(true);
        LinearLayout body=stack(a);
        inset(body,18,16);
        body.setBackground(bg(a,SURFACE,22));
        LinearLayout heading=row(a);
        add(heading,text(a,"Sort watchlist",22,INK,720),0,AUTO);
        ImageView close=icon(a,"close",MUTED,22);
        close.setContentDescription(tr("Close"));
        inset(close,12,12);
        tap(close,PAPER,24,sheet::dismiss);
        add(heading,close,46,46);
        add(body,heading,FILL,AUTO);
        gap(body,10);
        for(Order value:Order.values()) {
            boolean chosen=value==order;
            LinearLayout choice=row(a);
            inset(choice,14,12);
            choice.setMinimumHeight(dp(a,52));
            choice.setSelected(chosen);
            add(choice,text(a,value.title,16,chosen ? ACCENT : INK,chosen ? 700 : 550),0,AUTO);
            if(chosen) add(choice,icon(a,"check",ACCENT,22),22,22);
            tap(choice,chosen ? LIGHT : 0,14,()->{
                sheet.dismiss();
                order=value;
                Theme.preferences(a).edit().putString("watch_sort",order.name()).apply();
                if(order==Order.CUSTOM) {
                    resetFilter();
                    Toast.makeText(a,tr("Press and hold a row to move it."),Toast.LENGTH_SHORT).show();
                }
                redraw.run();
            });
            add(body,choice,FILL,AUTO);
        }
        ScrollView scroll=new ScrollView(a);
        scroll.addView(body,FILL,AUTO);
        sheet.setContentView(scroll);
        Window window=sheet.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setGravity(Gravity.BOTTOM);
        window.setWindowAnimations(android.animation.ValueAnimator.areAnimatorsEnabled() ? R.style.SheetMotion : 0);
        sheet.show();
        window.setLayout(Math.min(dp(a,660),a.getResources().getDisplayMetrics().widthPixels),AUTO);
    }
}

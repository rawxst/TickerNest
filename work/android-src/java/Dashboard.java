package app.stocktracker.india;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import static app.stocktracker.india.Ui.*;
import static app.stocktracker.india.Words.tr;

/** Display choices for Markets and the shared stock rows. */
final class Dashboard {
    private final Activity a;
    private final SharedPreferences prefs;
    private final MarketEngine engine;
    private final Runnable changed;
    private String[] covered;
    boolean showIndex, savedList, mini, compact;

    Dashboard(Activity activity,MarketEngine engine,Runnable changed) {
        a=activity;
        prefs=Theme.preferences(a);
        this.engine=engine;
        this.changed=changed;
        showIndex=prefs.getBoolean("index_card",true);
        savedList=prefs.getBoolean("markets_saved",false);
        mini=prefs.getBoolean("mini_charts",true);
        compact=prefs.getBoolean("compact_rows",false);
    }

    String[] symbols() {
        if(covered!=null) return covered;
        return engine.subscribed() ? new String[]{"NIFTY","SENSEX","BANKNIFTY"}
                : new String[]{"NIFTY","BANKNIFTY","NIFTYIT"};
    }

    void resetCoverage() { covered=null; }

    boolean applyCoverage(StockBook book) {
        if(!engine.hosted()) return false;
        String[] previous=symbols();
        covered=java.util.stream.Stream.of("NIFTY","SENSEX","BANKNIFTY")
                .filter(s->book.info(s)!=null && book.index(s)).toArray(String[]::new);
        return !Arrays.equals(previous,covered);
    }

    String[] indexNames() {
        String[] names=symbols().clone();
        for(int i=0;i<names.length;i++) {
            if("NIFTY".equals(names[i])) names[i]="NIFTY 50";
            if("BANKNIFTY".equals(names[i])) names[i]="NIFTY BANK";
            if("NIFTYIT".equals(names[i])) names[i]="NIFTY IT";
        }
        return names;
    }

    int openingIndex() {
        return Math.max(0,Arrays.asList(symbols()).indexOf(prefs.getString("opening_index","NIFTY")));
    }

    private Switch toggle(LinearLayout body,String title,String description,boolean checked) {
        LinearLayout row=row(a);
        inset(row,0,10);
        LinearLayout labels=stack(a);
        add(labels,text(a,title,16,INK,680),FILL,AUTO);
        if(description!=null) {
            gap(labels,4);
            add(labels,text(a,description,13,MUTED,500),FILL,AUTO);
        }
        add(row,labels,0,AUTO);
        gap(row,14);
        Switch control=new Switch(a) {
            private android.animation.ObjectAnimator squeeze;
            @Override public void setChecked(boolean value) {
                boolean changed=value!=isChecked();
                super.setChecked(value);
                if(!changed || !isShown() || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
                if(squeeze!=null) squeeze.cancel();
                squeeze=android.animation.ObjectAnimator.ofPropertyValuesHolder(this,
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X,getScaleX(),.89f,1.035f,1),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y,getScaleY(),1.09f,.97f,1));
                squeeze.setDuration(245);
                squeeze.start();
            }
        };
        StateListDrawable track=new StateListDrawable();
        int off=Theme.dark(a) ? 0xFF65686B : 0xFF888C90;
        int[] on={android.R.attr.state_checked};
        track.addState(on,bg(a,AMBER,16));
        track.addState(new int[]{},bg(a,off,16));
        GradientDrawable thumb=bg(a,WHITE,14);
        thumb.setSize(dp(a,24),dp(a,24));
        thumb.setStroke(dp(a,3),new ColorStateList(new int[][]{on,{}},new int[]{AMBER,off}));
        control.setThumbTintList(null);
        control.setTrackTintList(null);
        control.setSplitTrack(false);
        control.setTrackDrawable(track);
        control.setThumbDrawable(thumb);
        control.setSwitchMinWidth(dp(a,48));
        control.setContentDescription(tr(title));
        control.setChecked(checked);
        control.setMinHeight(dp(a,42));
        add(row,control,AUTO,AUTO);
        row.setOnClickListener(v->control.toggle());
        add(body,row,FILL,AUTO);
        return control;
    }

    void show() {
        Dialog dialog=new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        LinearLayout body=stack(a);
        inset(body,21,18);
        body.setBackground(bg(a,SURFACE,24));
        LinearLayout title=row(a);
        add(title,text(a,"Customize Markets",22,INK,750),0,AUTO);
        ImageView close=icon(a,"close",MUTED,22);
        close.setContentDescription(tr("Close"));
        inset(close,12,12);
        tap(close,PAPER,24,dialog::dismiss);
        add(title,close,46,46);
        add(body,title,FILL,AUTO);
        gap(body,6);
        String[] symbols=symbols();
        int[] selection={openingIndex(),savedList ? 1 : 0};
        Switch hero=toggle(body,"Index card","Choose the index shown at launch.",showIndex);
        if(symbols.length==0) ((View)hero.getParent()).setVisibility(View.GONE);
        Segments index=new Segments(a,indexNames(),selection[0],false,i->selection[0]=i,true);
        add(body,index,FILL,AUTO);
        index.setVisibility(showIndex && symbols.length>0 ? View.VISIBLE : View.GONE);
        hero.setOnCheckedChangeListener((button,checked)->index.setVisibility(checked && symbols.length>0 ? View.VISIBLE : View.GONE));
        gap(body,20);
        add(body,text(a,"Stocks on Markets",16,INK,680),FILL,AUTO);
        gap(body,10);
        Segments source=new Segments(a,new String[]{"Featured","Watchlist"},selection[1],false,i->selection[1]=i,true);
        add(body,source,FILL,AUTO);
        gap(body,15);
        Switch charts=toggle(body,"Mini charts","One month of closing prices on Markets and Watchlist.",mini);
        Switch dense=toggle(body,"Compact rows","Show more stocks with shorter rows.",compact);
        gap(body,12);
        TextView save=text(a,"Apply changes",16,ON_AMBER,700);
        save.setGravity(Gravity.CENTER);
        tap(save,AMBER,16,()->{
            showIndex=hero.isChecked();
            savedList=selection[1]==1;
            mini=charts.isChecked();
            compact=dense.isChecked();
            SharedPreferences.Editor editor=prefs.edit();
            if(symbols.length!=0) editor.putString("opening_index",symbols[selection[0]]);
            editor.putBoolean("index_card",showIndex)
                    .putBoolean("markets_saved",savedList).putBoolean("mini_charts",mini)
                    .putBoolean("compact_rows",compact).apply();
            dialog.dismiss();
            changed.run();
        });
        add(body,save,FILL,54);
        gap(body,5);
        TextView reset=text(a,"Restore defaults",14,ACCENT,650);
        reset.setGravity(Gravity.CENTER);
        tap(reset,0,15,()->{
            hero.setChecked(true);
            charts.setChecked(true);
            dense.setChecked(false);
            selection[0]=selection[1]=0;
            index.select(0);
            source.select(0);
        });
        add(body,reset,FILL,46);
        ScrollView scroll=new ScrollView(a);
        scroll.addView(body,FILL,AUTO);
        dialog.setContentView(scroll);
        Window window=dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setGravity(Gravity.BOTTOM);
        window.setWindowAnimations(android.animation.ValueAnimator.areAnimatorsEnabled() ? R.style.SheetMotion : 0);
        dialog.show();
        window.setLayout(Math.min(dp(a,660),a.getResources().getDisplayMetrics().widthPixels),AUTO);
    }
}

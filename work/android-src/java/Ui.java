package app.stocktracker.india;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.*;
import java.util.HashMap;

final class Ui {
    // Graphite and amber. The index panel keeps its contrast in either mode.
    static final int WHITE=0xFFFFFFFF, COAL=0xFF101214, PANEL=0xFF1C2024,
            PANEL_LABEL=0xFFBDC3C9, AMBER=0xFFFFC164, ON_AMBER=0xFF291B05,
            MINT=0xFF61DBB1, ROSE=0xFFFF8B87;
    static int INK, MUTED, ACCENT, LIGHT, PAPER, LINE, SURFACE, UP, DOWN;
    static final android.view.animation.Interpolator EASE =
            new android.view.animation.PathInterpolator(.22f,.68f,.18f,1f);
    static int alpha(int color,int opacity) { return (color & 0xFFFFFF) | (opacity << 24); }

    static void enter(View view, int distance) {
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        view.animate().cancel();
        view.setAlpha(.44f);
        view.setTranslationY(dp(view.getContext(),distance));
        view.animate().setInterpolator(EASE).alpha(1).translationY(0).setDuration(215).start();
    }

    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT, AUTO = ViewGroup.LayoutParams.WRAP_CONTENT;
    // The UI thread shares immutable font faces and resource IDs across screens.
    private static Typeface dmSans;
    private static final SparseArray<Typeface> weights = new SparseArray<>();
    private static final HashMap<String,Integer> iconIds = new HashMap<>();

    static int dp(Context c, int size) {
        return Math.round(size * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable bg(Context c, int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(c, radius));
        return shape;
    }

    static TextView text(Context c, String value, int sp, int color, int weight) {
        TextView label = new TextView(c);
        weight = weight>=700 ? 640 : weight>=600 ? 580 : weight>=500 ? 500 : 440;
        label.setFontFeatureSettings("tnum");
        if (dmSans == null) dmSans = c.getResources().getFont(R.font.dm_sans);
        label.setTypeface(dmSans);
        // Preserve system bold adjustments. Some Android versions keep variations on Paint.
        boolean unadjusted = label.getPaint().getTypeface() == dmSans;
        Typeface face = unadjusted ? weights.get(weight) : null;
        if (face != null) label.setTypeface(face);
        else {
            label.setFontVariationSettings("'wght' " + weight);
            face = label.getPaint().getTypeface();
            if (unadjusted && face != dmSans) weights.put(weight,face);
        }
        label.setTextSize(sp);
        label.setTextColor(color);
        label.setIncludeFontPadding(Words.language!=0);
        label.setText(Words.tr(value));
        label.setLetterSpacing(sp >= 22 ? -.032f : sp >= 16 ? -.01f : 0);
        return label;
    }

    // A ScrollView can lay out its entire content, and inactive tabs are prepared
    // off-screen. Delay inflating even local artwork until its first visible frame.
    private static final class VisibleImage extends ImageView implements ViewTreeObserver.OnPreDrawListener {
        private final Rect visible=new Rect();
        private int pending;
        private boolean observing;

        VisibleImage(Context context,int resource) {
            super(context);
            pending=resource;
            setScaleType(ScaleType.FIT_CENTER);
        }

        private void observe(boolean enabled) {
            if(enabled==observing) return;
            observing=enabled;
            if(enabled) getViewTreeObserver().addOnPreDrawListener(this);
            else getViewTreeObserver().removeOnPreDrawListener(this);
        }

        @Override public void onVisibilityAggregated(boolean shown) {
            super.onVisibilityAggregated(shown);
            observe(shown && pending!=0);
        }

        @Override protected void onDetachedFromWindow() {
            observe(false);
            super.onDetachedFromWindow();
        }

        @Override public boolean onPreDraw() {
            if(pending!=0 && isShown() && getLocalVisibleRect(visible)) {
                observe(false);
                setImageResource(pending);
                pending=0;
            }
            return true;
        }
    }

    static ImageView artwork(Context c,int id) { return new VisibleImage(c,id); }

    static ImageView icon(Context c, String name, int color, int size) {
        Integer id = iconIds.get(name);
        if (id == null) {
            id = c.getResources().getIdentifier("ic_" + name, "drawable", c.getPackageName());
            iconIds.put(name,id);
        }
        ImageView image=artwork(c,id);
        image.setColorFilter(color);
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return image;
    }

    static void tap(View v, int color, int radius, Runnable action) {
        Context c = v.getContext();
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(INK,28)),
                bg(c, color, radius), bg(c, WHITE, radius)));
        v.setFocusable(true);
        v.setOnClickListener(view -> action.run());
    }

    static void inset(View v, int x, int y) {
        Context c = v.getContext();
        v.setPadding(dp(c,x), dp(c,y), dp(c,x), dp(c,y));
    }

    static void add(LinearLayout parent, View child, int width, int height) {
        Context c = parent.getContext();
        parent.addView(child, new LinearLayout.LayoutParams(width > 0 ? dp(c,width) : width,
                height > 0 ? dp(c,height) : height, width == 0 || height == 0 ? 1 : 0));
    }

    static void gap(LinearLayout parent, int size) {
        boolean horizontal = parent.getOrientation() == LinearLayout.HORIZONTAL;
        add(parent, new Space(parent.getContext()), horizontal ? size : 1, horizontal ? 1 : size);
    }

    static LinearLayout row(Context c) {
        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return line;
    }

    static LinearLayout stack(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    static TextView single(TextView label) {
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }
}

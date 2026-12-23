package app.stocktracker.india;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

final class Theme {
    static SharedPreferences preferences(Context c) {
        return c.getSharedPreferences("native_state",Context.MODE_PRIVATE);
    }
    static boolean dark(Context c) {
        int mode = preferences(c).getInt("theme",0);
        return mode==0 ? (c.getResources().getConfiguration().uiMode &
                Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES : mode==2;
    }

    static void apply(Context c) {
        boolean dark=dark(c);
        Ui.INK = dark ? 0xFFF6F5F0 : 0xFF191B1C;
        Ui.MUTED = dark ? 0xFFABB1B8 : 0xFF60656B;
        Ui.ACCENT = dark ? Ui.AMBER : 0xFF935309;
        Ui.LIGHT = dark ? 0xFF3C3122 : 0xFFFFEBCB;
        Ui.PAPER = dark ? Ui.PANEL : 0xFFF4F4F2;
        Ui.LINE = dark ? 0xFF303438 : 0xFFE5E6E4;
        Ui.SURFACE = dark ? Ui.COAL : Ui.WHITE;
        Ui.UP = dark ? Ui.MINT : 0xFF007452;
        Ui.DOWN = dark ? Ui.ROSE : 0xFFBB3742;
        Words.language = preferences(c).getInt("language",0);
    }
}

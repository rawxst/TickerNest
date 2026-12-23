package app.stocktracker.india;

import android.content.Context;

// Only the class of the error and the first app source location. Never save messages, symbols or requests.
final class CrashNote {
    private static boolean installed;
    static synchronized void install(Context context) {
        if(installed) return;
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        if(previous==null) return;
        installed=true;
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try {
                String type=error.getClass().getSimpleName();
                for(StackTraceElement at:error.getStackTrace()) {
                    if(at.getClassName().startsWith("app.stocktracker.india.")) {
                        type+=" · "+at.getFileName()+" "+at.getLineNumber();
                        break;
                    }
                }
                Theme.preferences(context).edit().putString("last_crash",type).commit();
            } finally { previous.uncaughtException(thread,error); }
        });
    }
}

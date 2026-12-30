package com.liskovsoft.sharedutils.helpers;

import android.content.Context;
import com.liskovsoft.sharedutils.mylogger.Log;

/** The engine's messages go to the log: the app has its own way to say what went wrong. */
public final class MessageHelpers {
    public static void showMessage(Context ctx, String tag, Throwable ex) { Log.w(tag, String.valueOf(ex)); }
    public static void showMessage(Context ctx, String msg) { Log.w("YouTube", msg); }
    public static void showMessage(Context ctx, int resId) { Log.w("YouTube", "message " + resId); }
    public static void showLongMessage(Context ctx, String msg) { Log.w("YouTube", msg); }
    public static void showLongMessage(Context ctx, int resId) { Log.w("YouTube", "message " + resId); }
}

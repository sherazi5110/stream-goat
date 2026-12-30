package com.liskovsoft.sharedutils.locale;

import android.content.Context;
import java.util.Locale;

/** On a computer (the engine's own version asks Android). */
public final class LocaleUpdater {
    public static Locale getSavedLocale(Context context) { return Locale.getDefault(); }
    public static void clearCache() { }
}

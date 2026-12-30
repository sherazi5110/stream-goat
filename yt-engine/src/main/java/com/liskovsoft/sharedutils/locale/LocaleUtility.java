package com.liskovsoft.sharedutils.locale;

import android.content.Context;
import java.util.Locale;

/** On a computer (the engine's own version asks Android). */
public final class LocaleUtility {
    public static Locale getCurrentLocale(Context context) { return Locale.getDefault(); }
    public static String getScript(Locale locale) { return locale.getScript(); }
}

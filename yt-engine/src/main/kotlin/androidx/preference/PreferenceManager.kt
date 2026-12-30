package androidx.preference

object PreferenceManager {
    @JvmStatic fun getDefaultSharedPreferences(context: android.content.Context): android.content.SharedPreferences =
        context.getSharedPreferences(context.getPackageName() + "_preferences", 0)
}

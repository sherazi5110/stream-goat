package com.liskovsoft.sharedutils.helpers;

/** On a computer (the engine's own version asks Android). */
public final class DeviceHelpers {
    /** No web view: the engine then uses the YouTube clients that need no web page to be trusted. */
    public static boolean isWebViewSupported() { return false; }
    public static String getPrimaryAbi() { return android.os.Build.SUPPORTED_ABIS[0]; }
}

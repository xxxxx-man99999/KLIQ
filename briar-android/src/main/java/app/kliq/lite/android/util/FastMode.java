package app.kliq.lite.android.util;

import android.os.Build;

/**
 * The optional direct connection over iroh.
 */
public class FastMode {

	public static boolean isSupported() {
		return Build.VERSION.SDK_INT >= 24;
	}
}

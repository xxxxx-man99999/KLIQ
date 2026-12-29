package app.kliq.lite.android.util;

import android.os.Build;

/**
 * The optional direct connection over iroh. It is not wired up yet.
 */
public class FastMode {

	public static boolean isSupported() {
		return Build.VERSION.SDK_INT >= 24;
	}
}

package app.kliq.lite.android.util;

import android.content.Context;

import androidx.preference.PreferenceManager;

/**
 * Optional mode for slow or metered connections. Off by default.
 */
public class DataSaver {

	public static final String PREF_KEY = "pref_key_data_saver";

	public static boolean isEnabled(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx)
				.getBoolean(PREF_KEY, false);
	}
}

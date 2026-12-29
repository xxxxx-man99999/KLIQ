package app.kliq.lite.android.safety;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import app.kliq.lite.R;

import javax.annotation.Nullable;

/**
 * Terms acceptance and user reports. KLIQ has no server, so a report is an
 * email that the user reviews and sends.
 */
public class Safety {

	private static final String PREFS = "kliq-safety";
	private static final String KEY_ACCEPTED = "acceptedTermsVersion";
	private static final int TERMS_VERSION = 1;

	public static boolean hasAcceptedTerms(Context ctx) {
		return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
				.getInt(KEY_ACCEPTED, 0) >= TERMS_VERSION;
	}

	static void acceptTerms(Context ctx) {
		ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
				.putInt(KEY_ACCEPTED, TERMS_VERSION).apply();
	}

	/**
	 * Asks for a reason, then opens an email draft to the KLIQ safety address.
	 */
	public static void report(Context ctx, @Nullable String reportedName) {
		String[] reasons = ctx.getResources()
				.getStringArray(R.array.report_reasons);
		new MaterialAlertDialogBuilder(ctx, R.style.BriarDialogTheme)
				.setTitle(R.string.report)
				.setItems(reasons, (dialog, which) ->
						sendReport(ctx, reportedName, reasons[which]))
				.setNegativeButton(R.string.cancel, null)
				.show();
	}

	private static void sendReport(Context ctx, @Nullable String name,
			String reason) {
		String body = ctx.getString(R.string.report_body, reason,
				name == null ? "" : name);
		Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"));
		i.putExtra(Intent.EXTRA_EMAIL,
				new String[] {ctx.getString(R.string.kliq_safety_email)});
		i.putExtra(Intent.EXTRA_SUBJECT,
				ctx.getString(R.string.report_subject));
		i.putExtra(Intent.EXTRA_TEXT, body);
		try {
			ctx.startActivity(i);
		} catch (android.content.ActivityNotFoundException e) {
			Toast.makeText(ctx, R.string.report_no_email, Toast.LENGTH_LONG)
					.show();
		}
	}
}

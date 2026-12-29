package app.kliq.lite.android.settings;

import static java.util.logging.Logger.getLogger;
import static java.util.logging.Level.WARNING;
import app.kliq.lite.android.contact.BlockList;
import java.util.concurrent.Executor;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import org.briarproject.bramble.api.db.DbException;
import org.briarproject.bramble.api.db.DatabaseExecutor;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import app.kliq.lite.R;
import app.kliq.lite.android.mailbox.MailboxActivity;
import app.kliq.lite.android.safety.Safety;
import app.kliq.lite.android.util.ActivityLaunchers.GetImageAdvanced;
import app.kliq.lite.android.util.ActivityLaunchers.OpenImageDocumentAdvanced;
import org.briarproject.nullsafety.MethodsNotNullByDefault;
import org.briarproject.nullsafety.ParametersNotNullByDefault;

import javax.inject.Inject;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;

import static android.content.Intent.ACTION_SEND;
import static android.content.Intent.EXTRA_TEXT;
import static java.util.Objects.requireNonNull;
import static app.kliq.lite.android.AppModule.getAndroidComponent;
import static app.kliq.lite.android.TestingConstants.IS_DEBUG_BUILD;
import static app.kliq.lite.android.util.UiUtils.launchActivityToOpenFile;
import static app.kliq.lite.android.util.UiUtils.tryToStartActivity;

@MethodsNotNullByDefault
@ParametersNotNullByDefault
public class SettingsFragment extends PreferenceFragmentCompat {

	public static final String SETTINGS_NAMESPACE = "android-ui";

	private static final String PREF_KEY_AVATAR = "pref_key_avatar";
	private static final String PREF_KEY_SHARE_LINK = "pref_key_share_app_link";
	private static final String PREF_KEY_FEEDBACK = "pref_key_send_feedback";
	private static final String PREF_KEY_DEV = "pref_key_dev";
	private static final String PREF_KEY_EXPLODE = "pref_key_explode";
	private static final String PREF_KEY_MAILBOX = "pref_key_mailbox";

	private static final String DOWNLOAD_URL = "https://github.com/xxxxx-man99999/KLIQ/releases";

	@Inject
	BlockList blockList;
	@Inject
	@DatabaseExecutor
	Executor dbExecutor;
	@Inject
	ViewModelProvider.Factory viewModelFactory;

	private SettingsViewModel viewModel;
	private AvatarPreference prefAvatar;

	private final ActivityResultLauncher<String[]> docLauncher =
			registerForActivityResult(new OpenImageDocumentAdvanced(),
					this::onImageSelected);
	private final ActivityResultLauncher<String> contentLauncher =
			registerForActivityResult(new GetImageAdvanced(),
					this::onImageSelected);

	@Override
	public void onAttach(@NonNull Context context) {
		super.onAttach(context);
		getAndroidComponent(context).inject(this);
		viewModel = new ViewModelProvider(requireActivity(), viewModelFactory)
				.get(SettingsViewModel.class);
	}

	private void showBlockedUsers() {
		List<Map.Entry<String, String>> users =
				new ArrayList<>(blockList.getBlocked().entrySet());
		MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(
				requireContext(), R.style.BriarDialogTheme)
				.setTitle(R.string.blocked_users)
				.setNegativeButton(R.string.cancel, null);
		if (users.isEmpty()) {
			builder.setMessage(R.string.blocked_users_empty);
		} else {
			CharSequence[] names = new CharSequence[users.size()];
			for (int i = 0; i < names.length; i++) {
				names[i] = getString(R.string.unblock_user,
						users.get(i).getValue());
			}
			builder.setItems(names, (dialog, which) -> {
				String id = users.get(which).getKey();
				dbExecutor.execute(() -> {
					try {
						blockList.unblock(id);
					} catch (DbException e) {
						getLogger(SettingsFragment.class.getName())
								.log(WARNING, "Could not unblock", e);
					}
				});
			});
		}
		builder.show();
	}

	@Override
	public void onCreatePreferences(Bundle bundle, String s) {
		addPreferencesFromResource(R.xml.settings);

		prefAvatar = requireNonNull(findPreference(PREF_KEY_AVATAR));
		if (viewModel.shouldEnableProfilePictures()) {
			prefAvatar.setOnPreferenceClickListener(preference -> {
				launchActivityToOpenFile(requireContext(),
						docLauncher, contentLauncher, "image/*");
				return true;
			});
		} else {
			prefAvatar.setVisible(false);
		}

		Preference prefBlocked =
				requireNonNull(findPreference("pref_key_blocked"));
		prefBlocked.setOnPreferenceClickListener(preference -> {
			showBlockedUsers();
			return true;
		});

		Preference prefReport =
				requireNonNull(findPreference("pref_key_report"));
		prefReport.setOnPreferenceClickListener(preference -> {
					Safety.report(requireContext(), null);
					return true;
				});

		Preference prefMailbox =
				requireNonNull(findPreference(PREF_KEY_MAILBOX));
		prefMailbox.setOnPreferenceClickListener(preference -> {
			Intent i = new Intent(requireContext(), MailboxActivity.class);
			startActivity(i);
			return true;
		});

		Preference prefShareLink =
				requireNonNull(findPreference(PREF_KEY_SHARE_LINK));
		prefShareLink.setOnPreferenceClickListener(preference -> {
			String text = getString(R.string.share_app_link_text, DOWNLOAD_URL);
			Intent sendIntent = new Intent(ACTION_SEND);
			sendIntent.putExtra(EXTRA_TEXT, text);
			sendIntent.setType("text/plain");
			tryToStartActivity(requireActivity(),
					Intent.createChooser(sendIntent, null));
			return true;
		});
		Preference prefFeedback =
				requireNonNull(findPreference(PREF_KEY_FEEDBACK));
		prefFeedback.setVisible(false);

		Preference explode = requireNonNull(findPreference(PREF_KEY_EXPLODE));
		if (IS_DEBUG_BUILD) {
			explode.setOnPreferenceClickListener(preference -> {
				throw new RuntimeException("Boom!");
			});
		} else {
			PreferenceGroup dev = requireNonNull(findPreference(PREF_KEY_DEV));
			dev.setVisible(false);
		}
	}

	@Override
	public void onViewCreated(@NonNull View view,
			@Nullable Bundle savedInstanceState) {
		super.onViewCreated(view, savedInstanceState);

		viewModel.getOwnIdentityInfo().observe(getViewLifecycleOwner(), us ->
				prefAvatar.setOwnIdentityInfo(us)
		);
	}

	@Override
	public void onStart() {
		super.onStart();
		requireActivity().setTitle(R.string.settings_button);
	}

	private void onImageSelected(@Nullable Uri uri) {
		if (uri == null) return;
		DialogFragment dialog = ConfirmAvatarDialogFragment.newInstance(uri);
		dialog.show(getParentFragmentManager(),
				ConfirmAvatarDialogFragment.TAG);
	}

}

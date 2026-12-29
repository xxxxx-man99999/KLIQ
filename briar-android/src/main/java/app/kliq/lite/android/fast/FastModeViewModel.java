package app.kliq.lite.android.fast;

import android.app.Application;

import app.kliq.lite.android.viewmodel.DbViewModel;
import org.briarproject.bramble.api.contact.ContactId;
import org.briarproject.bramble.api.db.DatabaseExecutor;
import org.briarproject.bramble.api.db.DbException;
import org.briarproject.bramble.api.db.TransactionManager;
import org.briarproject.bramble.api.lifecycle.LifecycleManager;
import org.briarproject.bramble.api.properties.TransportPropertyManager;
import org.briarproject.bramble.api.settings.Settings;
import org.briarproject.bramble.api.settings.SettingsManager;
import org.briarproject.bramble.api.system.AndroidExecutor;
import org.briarproject.nullsafety.NotNullByDefault;

import java.util.concurrent.Executor;
import java.util.logging.Logger;

import javax.inject.Inject;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import static java.util.logging.Level.WARNING;
import static java.util.logging.Logger.getLogger;
import static org.briarproject.bramble.util.LogUtils.logException;
import static app.kliq.lite.android.fast.IrohConstants.ID;
import static app.kliq.lite.android.fast.IrohConstants.PREF_CONTACT_PREFIX;
import static app.kliq.lite.android.fast.IrohConstants.PROP_NODE_ID;

/**
 * Turns fast mode on or off for one contact.
 */
@NotNullByDefault
public class FastModeViewModel extends DbViewModel {

	private static final Logger LOG =
			getLogger(FastModeViewModel.class.getName());

	public enum Result {ON, OFF, NOT_READY}

	private final SettingsManager settingsManager;
	private final TransportPropertyManager transportPropertyManager;

	@Inject
	FastModeViewModel(Application application,
			@DatabaseExecutor Executor dbExecutor,
			LifecycleManager lifecycleManager,
			TransactionManager db,
			AndroidExecutor androidExecutor,
			SettingsManager settingsManager,
			TransportPropertyManager transportPropertyManager) {
		super(application, dbExecutor, lifecycleManager, db, androidExecutor);
		this.settingsManager = settingsManager;
		this.transportPropertyManager = transportPropertyManager;
	}

	public LiveData<Boolean> isEnabled(ContactId c) {
		MutableLiveData<Boolean> result = new MutableLiveData<>();
		runOnDbThread(() -> {
			try {
				String node = settingsManager.getSettings(ID.getString())
						.get(PREF_CONTACT_PREFIX + c.getInt());
				result.postValue(node != null && !node.isEmpty());
			} catch (DbException e) {
				logException(LOG, WARNING, e);
			}
		});
		return result;
	}

	public LiveData<Result> setEnabled(ContactId c, boolean enabled) {
		MutableLiveData<Result> result = new MutableLiveData<>();
		runOnDbThread(() -> {
			try {
				String node = "";
				if (enabled) {
					node = transportPropertyManager.getRemoteProperties(c, ID)
							.get(PROP_NODE_ID);
					if (node == null || node.isEmpty()) {
						result.postValue(Result.NOT_READY);
						return;
					}
				}
				Settings s = new Settings();
				s.put(PREF_CONTACT_PREFIX + c.getInt(), node);
				settingsManager.mergeSettings(s, ID.getString());
				result.postValue(enabled ? Result.ON : Result.OFF);
			} catch (DbException e) {
				logException(LOG, WARNING, e);
			}
		});
		return result;
	}
}

package app.kliq.lite.android.contact;

import org.briarproject.bramble.api.db.DatabaseExecutor;
import org.briarproject.bramble.api.db.DbException;
import org.briarproject.bramble.api.identity.Author;
import org.briarproject.bramble.api.identity.AuthorId;
import org.briarproject.bramble.api.settings.Settings;
import org.briarproject.bramble.api.settings.SettingsManager;
import org.briarproject.nullsafety.NotNullByDefault;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.logging.Logger;

import javax.inject.Inject;
import javax.inject.Singleton;

import static java.util.logging.Level.WARNING;
import static java.util.logging.Logger.getLogger;
import static org.briarproject.bramble.util.LogUtils.logException;
import static org.briarproject.bramble.util.StringUtils.toHexString;

/**
 * Authors blocked on this device. Their posts and messages in shared blogs,
 * groups and forums are hidden locally; nothing is sent to anyone.
 */
@Singleton
@NotNullByDefault
public class BlockList {

	private static final String NAMESPACE = "kliq-blocked";
	private static final Logger LOG = getLogger(BlockList.class.getName());

	private final SettingsManager settingsManager;
	// Author ID in hex to name. An empty name means unblocked.
	private final Map<String, String> blocked = new HashMap<>();

	@Inject
	BlockList(SettingsManager settingsManager,
			@DatabaseExecutor Executor dbExecutor) {
		this.settingsManager = settingsManager;
		dbExecutor.execute(this::load);
	}

	@DatabaseExecutor
	private void load() {
		try {
			Settings s = settingsManager.getSettings(NAMESPACE);
			synchronized (blocked) {
				blocked.putAll(s);
			}
		} catch (DbException e) {
			logException(LOG, WARNING, e);
		}
	}

	public boolean isBlocked(AuthorId id) {
		synchronized (blocked) {
			String name = blocked.get(toHexString(id.getBytes()));
			return name != null && !name.isEmpty();
		}
	}

	/**
	 * Returns the blocked authors, as author ID in hex to name.
	 */
	public Map<String, String> getBlocked() {
		synchronized (blocked) {
			Map<String, String> result = new HashMap<>(blocked);
			java.util.Iterator<String> i = result.values().iterator();
			while (i.hasNext()) if (i.next().isEmpty()) i.remove();
			return result;
		}
	}

	@DatabaseExecutor
	public void block(Author author) throws DbException {
		put(toHexString(author.getId().getBytes()), author.getName());
	}

	@DatabaseExecutor
	public void unblock(String id) throws DbException {
		put(id, "");
	}

	@DatabaseExecutor
	private void put(String id, String name) throws DbException {
		Settings s = new Settings();
		s.put(id, name);
		settingsManager.mergeSettings(s, NAMESPACE);
		synchronized (blocked) {
			blocked.put(id, name);
		}
	}
}

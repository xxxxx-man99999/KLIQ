package app.kliq.lite.android.fast;

import org.briarproject.bramble.api.plugin.TransportId;

public interface IrohConstants {

	TransportId ID = new TransportId("app.kliq.lite.iroh");

	// Transport property holding our public node ID
	String PROP_NODE_ID = "nodeId";

	// Settings: the secret key, and one entry per contact with fast mode on
	String PREF_SECRET_KEY = "secretKey";
	String PREF_CONTACT_PREFIX = "contact.";
}

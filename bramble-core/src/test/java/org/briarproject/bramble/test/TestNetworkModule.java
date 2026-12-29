package org.briarproject.bramble.test;

import org.briarproject.bramble.api.network.NetworkManager;
import org.briarproject.bramble.api.network.NetworkStatus;

import dagger.Module;
import dagger.Provides;

@Module
public class TestNetworkModule {

	@Provides
	NetworkManager provideNetworkManager() {
		return () -> new NetworkStatus(true, true, false);
	}
}

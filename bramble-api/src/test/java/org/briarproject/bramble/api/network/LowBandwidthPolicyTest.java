package org.briarproject.bramble.api.network;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LowBandwidthPolicyTest {

	@Test
	public void test2GPolicy() {
		NetworkStatus status = new NetworkStatus(true, false, false,
				CellularNetworkType.G2);
		assertEquals(LowBandwidthPolicy.CELLULAR_2G_CHUNK_BYTES,
				LowBandwidthPolicy.getChunkSize(status));
		assertTrue(LowBandwidthPolicy.shouldPreferText(status));
	}

	@Test
	public void test3GPolicy() {
		NetworkStatus status = new NetworkStatus(true, false, false,
				CellularNetworkType.G3);
		assertEquals(LowBandwidthPolicy.CELLULAR_3G_CHUNK_BYTES,
				LowBandwidthPolicy.getChunkSize(status));
	}

	@Test
	public void testAdaptiveSyncBatchCapacity() {
		int oneMessage = 33 * 1024;
		int normal = oneMessage * 2;
		NetworkStatus twoG = new NetworkStatus(true, false, false,
				CellularNetworkType.G2);
		NetworkStatus threeG = new NetworkStatus(true, false, false,
				CellularNetworkType.G3);
		NetworkStatus wifi = new NetworkStatus(true, true, false);
		assertEquals(oneMessage, AdaptiveTransfer.syncBatchCapacity(
				twoG, oneMessage, normal));
		assertEquals(oneMessage + (normal - oneMessage) / 2,
				AdaptiveTransfer.syncBatchCapacity(threeG, oneMessage, normal));
		assertEquals(normal, AdaptiveTransfer.syncBatchCapacity(
				wifi, oneMessage, normal));
	}

	@Test
	public void testAdaptiveRetryBackoff() {
		NetworkStatus twoG = new NetworkStatus(true, false, false,
				CellularNetworkType.G2);
		NetworkStatus threeG = new NetworkStatus(true, false, false,
				CellularNetworkType.G3);
		assertEquals(2000L, AdaptiveTransfer.retryDelayMs(twoG, 0));
		assertEquals(4000L, AdaptiveTransfer.retryDelayMs(twoG, 1));
		assertEquals(1000L, AdaptiveTransfer.retryDelayMs(threeG, 0));
		assertEquals(60000L, AdaptiveTransfer.retryDelayMs(twoG, 8));
	}

	@Test
	public void testWifiPolicy() {
		NetworkStatus status = new NetworkStatus(true, true, false);
		assertEquals(LowBandwidthPolicy.NORMAL_CHUNK_BYTES,
				LowBandwidthPolicy.getChunkSize(status));
		assertEquals(100, LowBandwidthPolicy.getRecommendedPollInterval(100,
				status));
	}
}

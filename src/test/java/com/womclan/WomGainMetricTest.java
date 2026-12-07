package com.womclan;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WomGainMetricTest
{
	private static final WomGain SKILLER = new WomGain("skiller", "Skiller", 5_000_000, 6.0, 0.0);
	private static final WomGain BOSSER = new WomGain("bosser", "bosser", 100, 0.001, 12.0);
	private static final WomGain ALSO = new WomGain("also", "Also", 100, 0.0, 0.0);
	private static final WomGain IDLE = new WomGain("idle", "Idle", 0, 0.0, 0.0);

	private static List<String> names(WomGainMetric metric)
	{
		return metric.rank(Arrays.asList(IDLE, BOSSER, SKILLER, ALSO)).stream()
			.map(WomGain::getDisplayName)
			.collect(Collectors.toList());
	}

	@Test
	public void ranksOnlyMembersWithAGainBreakingTiesByName()
	{
		assertEquals(Arrays.asList("Skiller", "Also", "bosser"), names(WomGainMetric.XP));
		assertEquals(Arrays.asList("Skiller"), names(WomGainMetric.EHP));
		assertEquals(Arrays.asList("bosser"), names(WomGainMetric.EHB));
	}

	@Test
	public void gainsTooSmallToPrintDoNotCount()
	{
		assertFalse(WomGainMetric.EHP.hasGain(BOSSER));
		assertTrue(WomGainMetric.isActive(BOSSER));
		assertFalse(WomGainMetric.isActive(IDLE));
	}

	@Test
	public void profileLinksEncodeSpaces()
	{
		assertEquals("https://wiseoldman.net/players/iron%20alpha", WomLinks.playerUrl("iron alpha"));
		assertEquals("https://wiseoldman.net/groups/2300", WomLinks.groupUrl(2300));
	}

	@Test
	public void statusSaysWhenEarlierGainsCouldNotBeRefreshed()
	{
		WomGains gains = WomGains.loaded(Arrays.asList(SKILLER), 1_000);

		assertEquals("1 member gained in the past 7 days · updated just now",
			WomFormat.gainsStatus(gains, 1, 1_000));
		assertEquals("Couldn't refresh · 1 member gained in the past 7 days · updated 5 mins ago",
			WomFormat.gainsStatus(gains.afterFailure("boom"), 1, 301_000));
		assertTrue(gains.afterFailure("boom").needsRefresh(1_001));
		assertFalse(gains.needsRefresh(1_001));
		assertTrue(gains.needsRefresh(1_000 + WomGains.MAX_AGE_MS));
	}
}

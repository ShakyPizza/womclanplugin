package com.womclan;

import lombok.Value;

import java.util.List;

/** The weekly gains feed together with when it was last fetched successfully. */
@Value
class WomGains
{
	static final long MAX_AGE_MS = 60 * 60 * 1_000L;

	WomHistory<WomGain> history;

	/** Epoch millis of the fetch that produced the entries, or 0 when there are none. */
	long fetchedAtMs;

	static WomGains pending()
	{
		return new WomGains(WomHistory.pending(), 0);
	}

	static WomGains loaded(List<WomGain> entries, long fetchedAtMs)
	{
		return new WomGains(WomHistory.loaded(entries), fetchedAtMs);
	}

	WomGains afterFailure(String error)
	{
		return new WomGains(history.afterFailure(error), fetchedAtMs);
	}

	boolean needsRefresh(long nowMs)
	{
		return !history.isAvailable() || history.isStale() || nowMs - fetchedAtMs >= MAX_AGE_MS;
	}
}

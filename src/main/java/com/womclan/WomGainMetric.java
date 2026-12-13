package com.womclan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;

/** The measures the weekly leaderboard can be ranked by. */
enum WomGainMetric
{
	XP("XP gained", gain -> gain.getXp(), 1.0),
	EHP("EHP gained", WomGain::getEhp, 0.005),
	EHB("EHB gained", WomGain::getEhb, 0.005);

	private final String label;
	private final ToDoubleFunction<WomGain> value;
	/** The smallest gain that does not print as zero. */
	private final double minimum;

	WomGainMetric(String label, ToDoubleFunction<WomGain> value, double minimum)
	{
		this.label = label;
		this.value = value;
		this.minimum = minimum;
	}

	double value(WomGain gain)
	{
		return value.applyAsDouble(gain);
	}

	boolean hasGain(WomGain gain)
	{
		return value(gain) >= minimum;
	}

	/** Members with a gain in this measure, biggest first, with names breaking ties. */
	List<WomGain> rank(List<WomGain> gains)
	{
		List<WomGain> ranked = new ArrayList<>();
		for (WomGain gain : gains)
		{
			if (hasGain(gain))
			{
				ranked.add(gain);
			}
		}
		ranked.sort(Comparator.comparingDouble(value).reversed()
			.thenComparing(WomGain::getDisplayName, String.CASE_INSENSITIVE_ORDER));
		return ranked;
	}

	String leaderboard(List<WomGain> ranked)
	{
		StringBuilder text = new StringBuilder("Weekly ").append(label).append("\n```");
		for (int i = 0; i < Math.min(WomGainsChart.BARS, ranked.size()); i++)
		{
			WomGain gain = ranked.get(i);
			String amount = this == XP ? WomFormat.integer(gain.getXp()) : shortValue(gain);
			text.append(String.format(Locale.US, "\n%2d. %-12s %15s", i + 1, gain.getDisplayName(), amount));
		}
		return text.append("\n```").toString();
	}

	/** Compact form for the chart, where the exact figure is a hover away. */
	String shortValue(WomGain gain)
	{
		return this == XP
			? WomFormat.abbreviate(gain.getXp())
			: String.format(Locale.US, "%,.2f", value(gain));
	}

	/** Whether anyone gained anything at all, which earns a member a row in the table. */
	static boolean isActive(WomGain gain)
	{
		return XP.hasGain(gain) || EHP.hasGain(gain) || EHB.hasGain(gain);
	}

	@Override
	public String toString()
	{
		return label;
	}
}

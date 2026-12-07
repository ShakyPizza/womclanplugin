package com.womclan;

import lombok.Value;

/** What one member gained over the past week. */
@Value
class WomGain
{
	String username;
	String displayName;
	long xp;
	double ehp;
	double ehb;
}

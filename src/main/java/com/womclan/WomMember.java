package com.womclan;

import lombok.Value;

@Value
public class WomMember
{
	String displayName;
	String role;
	long totalXp;
	double ehp;
	double ehb;

	/** The API's canonical name, used to address the player's profile. */
	String username;
}

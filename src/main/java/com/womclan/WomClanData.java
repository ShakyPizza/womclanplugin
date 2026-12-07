package com.womclan;

import lombok.Value;
import lombok.With;

import java.util.List;

@Value
public class WomClanData
{
	/** The WOM group this data belongs to, so a surface never labels it as another group's. */
	int groupId;

	WomClanInfo info;
	List<WomMember> members;
	WomHistory<WomAchievement> achievements;
	WomHistory<WomGroupActivity> activity;
	WomHistory<WomNameChange> nameChanges;

	/** Fetched only when its tab is opened, so it keeps its own freshness. */
	@With
	WomGains weeklyGains;

	/** Records that the history feeds could not be refreshed, keeping whatever was already loaded. */
	WomClanData withHistoryFailure(String error)
	{
		return new WomClanData(groupId, info, members, achievements.afterFailure(error),
			activity.afterFailure(error), nameChanges.afterFailure(error), weeklyGains);
	}
}

# WOM Clan Stats

WOM Clan Stats brings your Wise Old Man group into RuneLite so you can keep an eye on clan members without leaving the client.

It adds a RuneLite sidebar panel with your clan summary, a searchable member list, manual syncing, automatic refreshes, and an optional larger window with weekly gains, sortable tables and recent activity.

## Overview

- Clan overview with name, clan chat, member count, total XP, total EHP, and total EHB
- Searchable member list in the RuneLite sidebar
- Member roles shown next to each player
- Manual `Sync Now` button
- Automatic refresh every hour, if enabled
- Persistent per-clan cache, so the last successful data is available immediately after restart
- Larger `Clan Details` window for sortable member stats
- Weekly gains leaderboard for XP, EHP and EHB, with a top 10 chart
- Links to your clan and its players on Wise Old Man
- Recent achievements, joins, leaves, and name changes in the expanded window

## Setup

1. Open your clan or group on [Wise Old Man](https://wiseoldman.net).
2. Copy the numeric group ID from the URL.
3. Open RuneLite settings.
4. Find `WOM Clan Stats`.
5. Paste the ID into `WOM Group ID`.
6. Open the WOM Clan Stats sidebar and click `Sync Now`.

For example, if the Wise Old Man URL ends with `/groups/2300`, your group ID is `2300`.

## Using The Sidebar

The sidebar is the main view for day-to-day use.

At the top, you can:

- Click `Sync Now` to fetch the latest Wise Old Man data
- Open the larger table view with `Clan Details`
- See whether the plugin has synced recently

Routine sidebar syncs make one WOM request for the clan and its members. The three recent-history
feeds are loaded only when you open `Clan Details`, then cached separately for one hour. Weekly
gains are one more request, made only when you open their tab and cached for one hour.

If a refresh fails, the last data that loaded successfully stays on screen.

Below that, the clan summary shows:

- Members
- XP
- EHP
- EHB

The search bar filters the member list by player name. The list updates as you type.

Click the clan name to open your clan on Wise Old Man. Double-click or right-click a member to
open their profile.

## Expanded Window

Click `Clan Details` to open a separate window with more detailed tables.

The `Members` tab includes:

- Rank
- Name
- Role
- Total XP
- EHP
- EHB

You can sort the table columns and use the search field to filter members.

The `Weekly Gains` tab ranks members by what they gained in the past 7 days. Choose XP, EHP or EHB
to change the top 10 chart and the table order. Gains are measured between the updates Wise Old Man
has recorded, so a player who has not been updated this week may be missing.

The clan totals include all gains recorded by Wise Old Man for the week. Searching filters only
the table and shows how many members match. Use `Copy top 10` to copy the chart's leaderboard
for Discord. The selected metric determines the ranking even if you sort or filter the table.

Double-click or right-click a player in either tab to open their profile. `Open on Wise Old Man` in
the window header opens your clan's page.

The expanded window also includes tabs for recent achievements, recent group activity, and recent clan name changes.

## Settings

| Setting | What it does |
|---|---|
| `WOM Group ID` | The Wise Old Man group to sync |
| `Auto-refresh (every 1 hour)` | Automatically refreshes data while RuneLite is running |

Auto-refresh is enabled by default. You can still use `Sync Now` whenever you want an immediate update, subject to the 5 minute manual sync cooldown.

The cooldown and any server-provided `Retry-After` deadline survive RuneLite restarts. When WOM
reports its request budget, hover the sync status to see the remaining requests and reset time.

## Troubleshooting

If the panel says `Set Group ID in config`, add your Wise Old Man group ID in the plugin settings.

If syncing fails, check that:

- The group ID is correct
- Wise Old Man is reachable
- RuneLite has an internet connection
- The group exists on Wise Old Man

If the member list is empty after syncing, confirm that the Wise Old Man group has members listed on the website.

## Local Development

This section is only needed if you are building or testing the plugin from source.

Run the plugin in RuneLite developer mode:

```bash
./gradlew run
```

Run tests:

```bash
./gradlew test
```

Build the project:

```bash
./gradlew build
```

Build a fat jar:

```bash
./gradlew shadowJar
```

package com.womclan;

import com.google.inject.Provides;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

import javax.inject.Inject;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@PluginDescriptor(
	name = "WOM Clan Stats",
	description = "Displays Wise Old Man clan member stats (Total XP, EHP, EHB) in a sidebar panel",
	tags = {"wom", "clan", "xp", "ehb", "ehp", "wise old man", "hiscores"}
)
public class WomClanPlugin extends Plugin
{
	private static final int AUTO_REFRESH_MINUTES = 60;
	private static final String NETWORK_STATE_GROUP = "womclan.network";
	private static final String MANUAL_ALLOWED_AT_KEY = "manualAllowedAt";
	private static final String SERVER_RETRY_AT_KEY = "serverRetryAt";
	private static final String RATE_LIMITED = "WOM rate limit reached; try again in a few minutes";

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private WomClanConfig config;

	@Inject
	private WomApiClient apiClient;

	@Inject
	private ConfigManager configManager;

	@Inject
	private WomWindowGeometry windowGeometry;

	/** Restores and records the expanded window's size and position across openings. */
	WomWindowGeometry windowGeometry()
	{
		return windowGeometry;
	}

	private final WomSyncState syncState = new WomSyncState();

	/** Held while replacing {@link #currentData}, so a group change cannot interleave with it. */
	private final Object dataLock = new Object();

	/** The generation with a gains request queued or running, or -1. */
	private final AtomicInteger gainsPending = new AtomicInteger(-1);

	private volatile WomClanPanel panel;
	private NavigationButton navButton;
	private ScheduledExecutorService executor;
	private ScheduledFuture<?> autoRefreshTask;
	private volatile WomClanData currentData;
	private volatile long historyCachedAtMs;

	@Override
	protected void startUp() throws Exception
	{
		syncState.restoreDeadlines(
			readDeadline(MANUAL_ALLOWED_AT_KEY),
			readDeadline(SERVER_RETRY_AT_KEY));
		panel = new WomClanPanel(this);
		restoreCachedData();

		navButton = NavigationButton.builder()
			.tooltip("WOM Clan Stats")
			.icon(buildIcon())
			.priority(7)
			.panel(panel)
			.build();

		clientToolbar.addNavigation(navButton);

		executor = Executors.newSingleThreadScheduledExecutor();
		scheduleAutoRefresh();
	}

	@Override
	protected void shutDown() throws Exception
	{
		cancelAutoRefresh();

		if (executor != null)
		{
			executor.shutdownNow();
			executor = null;
		}

		clientToolbar.removeNavigation(navButton);

		// Orphan anything still in flight, and free claims held by tasks that will now never run.
		synchronized (dataLock)
		{
			syncState.reset();
			syncState.release();
			currentData = null;
			historyCachedAtMs = 0;
		}
		gainsPending.set(-1);

		if (panel != null)
		{
			panel.shutdown();
			panel = null;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!"womclan".equals(event.getGroup()))
		{
			return;
		}

		// A different group invalidates everything on screen, including the "last synced" time:
		// leaving the old clan's members visible under the new group's name would be a lie.
		boolean groupChanged = "groupId".equals(event.getKey());
		if (groupChanged)
		{
			WomClanCache.CachedClan cached = isGroupConfigured()
				? apiClient.loadCachedClanData(config.groupId()) : null;
			synchronized (dataLock)
			{
				syncState.reset();
				currentData = cached == null ? null : cached.getData();
				historyCachedAtMs = cached == null ? 0 : cached.getHistoryCachedAtMs();
				if (cached != null)
				{
					syncState.recordCached(cached.getGroupCachedAtMs());
				}
			}
			onPanel(panel ->
			{
				panel.clearClanData();
				panel.setGroupConfigured(isGroupConfigured());
				if (cached != null)
				{
					panel.updateClanData(cached.getData());
				}
			});
		}

		// Re-schedule whenever groupId or autoRefresh toggle changes
		cancelAutoRefresh();
		scheduleAutoRefresh();

		// scheduleAutoRefresh fetches straight away when it is enabled. With it turned off, a group
		// change still deserves one fetch, so setup does not hand back an empty panel.
		// Queued rather than claimed here: a request for the previous group may still be running,
		// and the executor runs this one after it.
		if (groupChanged && isGroupConfigured() && !config.autoRefresh()
			&& executor != null && !executor.isShutdown())
		{
			executor.submit(this::autoFetch);
		}
	}

	/**
	 * Called by the panel's Sync Now button. Does nothing when a fetch is already running or the
	 * manual cooldown has not elapsed; callers read {@link #syncStatus()} to explain why.
	 */
	void requestManualSync()
	{
		if (executor == null || executor.isShutdown())
		{
			return;
		}

		if (syncState.beginManualFetch(System.currentTimeMillis()))
		{
			persistNetworkGate();
			executor.submit(this::fetchAndUpdate);
		}
	}

	/** Loads stale or missing detail feeds on demand when the expanded window is opened. */
	void requestHistorySync()
	{
		long now = System.currentTimeMillis();
		WomClanData base = currentData;
		if (base == null || executor == null || executor.isShutdown()
			|| historyCachedAtMs > 0 && now - historyCachedAtMs < WomClanCache.HISTORY_MAX_AGE_MS)
		{
			return;
		}

		int generation = syncState.generation();
		if (syncStatus().getServerBackoffRemainingMs() > 0)
		{
			// Say so, instead of leaving the tabs reading "Loading" for a request never made.
			replaceData(generation, data -> data.withHistoryFailure(RATE_LIMITED));
			return;
		}

		if (syncState.beginAutoFetch(now))
		{
			executor.submit(this::fetchHistoryAndUpdate);
			onPanel(WomClanPanel::refreshSyncStatus);
		}
	}

	/** Loads weekly gains on demand when their tab is on screen. */
	void requestGainsSync()
	{
		WomClanData base = currentData;
		if (base == null || executor == null || executor.isShutdown()
			|| !base.getWeeklyGains().needsRefresh(System.currentTimeMillis()))
		{
			return;
		}

		int generation = syncState.generation();
		if (syncStatus().getServerBackoffRemainingMs() > 0)
		{
			replaceData(generation, data -> data.withWeeklyGains(data.getWeeklyGains().afterFailure(RATE_LIMITED)));
			return;
		}

		// Not part of the shared fetch gate: the single-threaded executor already queues it behind
		// whatever is running, whereas being refused would strand the tab on "Loading".
		if (gainsPending.getAndSet(generation) != generation)
		{
			executor.submit(() -> fetchGainsAndUpdate(generation));
		}
	}

	boolean isGroupConfigured()
	{
		return config.groupId() > 0;
	}

	/**
	 * Stores a group id chosen from the panel's setup state. Writing through ConfigManager keeps the
	 * plugin's own settings the single source of truth, and the resulting ConfigChanged drives the
	 * panel out of setup and into its first fetch.
	 */
	void setGroupId(int groupId)
	{
		configManager.setConfiguration("womclan", "groupId", groupId);
	}

	/** The current refresh state, shared by every surface that offers a refresh. */
	WomSyncStatus syncStatus()
	{
		return syncState.snapshot(System.currentTimeMillis());
	}

	// ── Private helpers ────────────────────────────────────────────────────────

	private void scheduleAutoRefresh()
	{
		if (!config.autoRefresh() || executor == null || executor.isShutdown())
		{
			return;
		}

		// Fetch immediately on startup / config change, then every 60 min
		autoRefreshTask = executor.scheduleAtFixedRate(
			this::autoFetch,
			0, AUTO_REFRESH_MINUTES, TimeUnit.MINUTES
		);
	}

	private void cancelAutoRefresh()
	{
		if (autoRefreshTask != null)
		{
			autoRefreshTask.cancel(false);
			autoRefreshTask = null;
		}
	}

	private void autoFetch()
	{
		// A scheduled refresh that lands on top of a running one is simply skipped; it must not
		// touch the manual cooldown either way.
		if (syncState.beginAutoFetch(System.currentTimeMillis()))
		{
			fetchAndUpdate();
		}
	}

	private void fetchAndUpdate()
	{
		// Read before the group id, so a change between the two is seen as superseding this fetch.
		int generation = syncState.generation();
		int groupId = config.groupId();

		if (groupId <= 0)
		{
			syncState.recordNotConfigured();
			onPanel(WomClanPanel::refreshSyncStatus);
			return;
		}

		onPanel(WomClanPanel::refreshSyncStatus);

		try
		{
			WomClanData clanData = apiClient.fetchClanData(groupId);
			WomClanCache.CachedClan cached = apiClient.loadCachedClanData(groupId);
			synchronized (dataLock)
			{
				if (!syncState.recordSuccess(generation, System.currentTimeMillis()))
				{
					return;
				}
				currentData = clanData;
				historyCachedAtMs = cached == null ? 0 : cached.getHistoryCachedAtMs();
			}
			onPanel(p ->
			{
				if (!syncState.isCurrent(generation))
				{
					return;
				}
				p.updateClanData(currentData);
				requestVisibleDetails(p);
			});
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("WOM Clan Stats: failed to fetch group {}: {}", groupId, e.toString());
			String message = describe(e);
			if (syncState.recordFailure(generation, message))
			{
				onPanel(p ->
				{
					if (syncState.isCurrent(generation))
					{
						p.showError(message);
						requestVisibleDetails(p);
					}
				});
			}
		}
		finally
		{
			applyAndPersistRateLimit();
		}
	}

	/**
	 * Details may be open and waiting on feeds that are stale or missing. Asked after a failed
	 * refresh too, so an open tab ends up with an answer instead of reading "Loading" forever.
	 */
	private void requestVisibleDetails(WomClanPanel current)
	{
		if (current.isDetailsVisible())
		{
			requestHistorySync();
		}
		if (current.isGainsVisible())
		{
			requestGainsSync();
		}
	}

	private void fetchHistoryAndUpdate()
	{
		int generation = syncState.generation();
		try
		{
			WomClanData latest = currentData;
			if (latest == null)
			{
				return;
			}

			WomClanData updated = apiClient.fetchClanHistory(latest.getGroupId(), latest);
			WomClanCache.CachedClan cached = apiClient.loadCachedClanData(latest.getGroupId());
			synchronized (dataLock)
			{
				if (!syncState.isCurrent(generation))
				{
					return;
				}
				historyCachedAtMs = cached == null ? 0 : cached.getHistoryCachedAtMs();
				replaceData(generation, data -> updated.withWeeklyGains(data.getWeeklyGains()));
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("WOM Clan Stats: failed to fetch clan details: {}", e.toString());
			replaceData(generation, data -> data.withHistoryFailure(describe(e)));
		}
		finally
		{
			// Optional feeds say nothing about how fresh the member list is.
			syncState.release();
			applyAndPersistRateLimit();
		}
	}

	private void fetchGainsAndUpdate(int generation)
	{
		try
		{
			WomClanData latest = currentData;
			if (latest == null || !syncState.isCurrent(generation))
			{
				return;
			}

			WomGains gains = apiClient.fetchWeeklyGains(latest.getGroupId());
			replaceData(generation, data -> data.withWeeklyGains(gains));
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("WOM Clan Stats: failed to fetch weekly gains: {}", e.toString());
			replaceData(generation, data -> data.withWeeklyGains(data.getWeeklyGains().afterFailure(describe(e))));
		}
		finally
		{
			gainsPending.compareAndSet(generation, -1);
			applyAndPersistRateLimit();
		}
	}

	/** Applies a change to the loaded data and redraws, unless the group has changed since. */
	private void replaceData(int generation, UnaryOperator<WomClanData> change)
	{
		synchronized (dataLock)
		{
			if (!syncState.isCurrent(generation) || currentData == null)
			{
				return;
			}
			currentData = change.apply(currentData);
		}
		onPanel(p ->
		{
			WomClanData data = currentData;
			if (syncState.isCurrent(generation) && data != null)
			{
				p.updateClanData(data);
			}
		});
	}

	private static String describe(Exception e)
	{
		return e.getMessage() == null ? "Unexpected error" : e.getMessage();
	}

	private void restoreCachedData()
	{
		int groupId = config.groupId();
		if (groupId <= 0)
		{
			return;
		}

		WomClanCache.CachedClan cached = apiClient.loadCachedClanData(groupId);
		if (cached == null)
		{
			return;
		}

		currentData = cached.getData();
		historyCachedAtMs = cached.getHistoryCachedAtMs();
		syncState.recordCached(cached.getGroupCachedAtMs());
		panel.updateClanData(currentData);
	}

	private void applyAndPersistRateLimit()
	{
		syncState.applyRateLimit(apiClient.rateLimitStatus());
		persistNetworkGate();
		onPanel(WomClanPanel::refreshSyncStatus);
	}

	private long readDeadline(String key)
	{
		String value = configManager.getConfiguration(NETWORK_STATE_GROUP, key);
		if (value == null)
		{
			return 0;
		}
		try
		{
			return Long.parseLong(value);
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}

	private void persistNetworkGate()
	{
		configManager.setConfiguration(NETWORK_STATE_GROUP, MANUAL_ALLOWED_AT_KEY,
			Long.toString(syncState.getManualAllowedAtMs()));
		configManager.setConfiguration(NETWORK_STATE_GROUP, SERVER_RETRY_AT_KEY,
			Long.toString(syncState.getServerRetryAtMs()));
	}

	/** Runs a panel update on the EDT, skipping it if the plugin shut down in the meantime. */
	private void onPanel(Consumer<WomClanPanel> action)
	{
		SwingUtilities.invokeLater(() ->
		{
			WomClanPanel current = panel;
			if (current != null)
			{
				action.accept(current);
			}
		});
	}

	/** Creates a small 16×16 icon programmatically (blue rounded square with "W"). */
	private BufferedImage buildIcon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

		// Background
		g.setColor(new Color(30, 130, 200));
		g.fillRoundRect(0, 0, 15, 15, 5, 5);

		// "W" letter
		g.setColor(Color.WHITE);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
		FontMetrics fm = g.getFontMetrics();
		String letter = "W";
		int x = (16 - fm.stringWidth(letter)) / 2;
		int y = (16 - fm.getHeight()) / 2 + fm.getAscent();
		g.drawString(letter, x, y);
		g.dispose();

		return img;
	}

	@Provides
	WomClanConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(WomClanConfig.class);
	}
}

package com.womclan;

import net.runelite.client.ui.FontManager;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** The weekly leaderboard: a top-ten chart over a sortable table of everyone who gained anything. */
class WomGainsTab extends JPanel
{
	private static final int RANK_COLUMN = 0;
	private static final int NAME_COLUMN = 1;
	private static final int FIRST_METRIC_COLUMN = 2;
	/** A number rather than null: Swing sorts nulls ahead of everything before comparing. */
	private static final int UNRANKED = Integer.MAX_VALUE;
	/** Enough for the header and a few rows, so a small window cannot squeeze the table away. */
	private static final int MIN_TABLE_HEIGHT = 90;
	private static final String COVERAGE_NOTE = "Gains are measured between the updates Wise Old Man has "
		+ "recorded for each player. Anyone not updated this week may be missing.";

	private final DefaultTableModel model = createModel();
	private final JTable table = new WomExpandedWindow.WomTable(model, -1);
	private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
	private final WomGainsChart chart = new WomGainsChart();
	private final JComboBox<WomGainMetric> metricCombo = new JComboBox<>(WomGainMetric.values());
	private final JTextField searchField = new JTextField(14);
	private final JButton clearButton = new JButton("Clear");
	private final JLabel totalsLabel = new JLabel();
	private final JButton copyButton = new JButton("Copy top 10");
	private String leaderboard;
	private final JLabel statusLabel = new JLabel();

	private WomGains gains = WomGains.pending();
	/** Members behind the table rows, in model order. */
	private final List<WomGain> rows = new ArrayList<>();

	WomGainsTab()
	{
		super(new BorderLayout(0, 0));

		table.setRowSorter(sorter);
		installRankSort(sorter);
		table.getColumnModel().getColumn(RANK_COLUMN).setPreferredWidth(60);
		table.getColumnModel().getColumn(RANK_COLUMN).setMaxWidth(80);
		table.getColumnModel().getColumn(NAME_COLUMN).setPreferredWidth(220);
		table.getColumnModel().getColumn(RANK_COLUMN).setCellRenderer(new RankRenderer());
		table.getColumnModel().getColumn(2).setCellRenderer(new WomExpandedWindow.IntegerRenderer());
		table.getColumnModel().getColumn(3).setCellRenderer(new WomExpandedWindow.DecimalRenderer());
		table.getColumnModel().getColumn(4).setCellRenderer(new WomExpandedWindow.DecimalRenderer());
		WomLinks.installOnRows(table, row -> rows.get(row).getUsername());

		metricCombo.addActionListener(e -> rebuild(true));

		searchField.setFont(FontManager.getRunescapeSmallFont());
		searchField.setToolTipText("Filter the table by player name");
		searchField.getDocument().addDocumentListener(new DocumentListener()
		{
			public void insertUpdate(DocumentEvent e) { applyFilter(); }
			public void removeUpdate(DocumentEvent e) { applyFilter(); }
			public void changedUpdate(DocumentEvent e) { applyFilter(); }
		});
		clearButton.setEnabled(false);
		clearButton.setFocusPainted(false);
		clearButton.addActionListener(e -> searchField.setText(""));

		JPanel rankControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		rankControls.add(new JLabel("Top " + WomGainsChart.BARS + " by:"));
		rankControls.add(Box.createHorizontalStrut(6));
		rankControls.add(metricCombo);

		JPanel searchControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		searchControls.add(new JLabel("Search player:"));
		searchControls.add(searchField);
		searchControls.add(clearButton);

		JPanel controls = new JPanel(new BorderLayout(8, 0));
		controls.add(rankControls, BorderLayout.WEST);
		controls.add(searchControls, BorderLayout.EAST);

		JPanel heading = new JPanel(new BorderLayout(0, 4));
		heading.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		heading.add(controls, BorderLayout.NORTH);
		heading.add(statusLabel, BorderLayout.CENTER);

		copyButton.setToolTipText("Copy the clan leaderboard for Discord, ignoring table filters and sorting");
		copyButton.addActionListener(e -> copyLeaderboard());
		JPanel summary = new JPanel(new BorderLayout(6, 0));
		summary.add(totalsLabel, BorderLayout.CENTER);
		summary.add(copyButton, BorderLayout.EAST);
		heading.add(summary, BorderLayout.SOUTH);

		JScrollPane tableScroll = new JScrollPane(table);
		tableScroll.setMinimumSize(new Dimension(0, MIN_TABLE_HEIGHT));

		JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, chart, tableScroll);
		split.setResizeWeight(0.35);
		split.setBorder(null);

		add(heading, BorderLayout.NORTH);
		add(split, BorderLayout.CENTER);

		statusLabel.setToolTipText(COVERAGE_NOTE);
		rebuild(true);
	}

	static void installRankSort(TableRowSorter<DefaultTableModel> sorter)
	{
		sorter.setComparator(RANK_COLUMN, (Integer a, Integer b) ->
		{
			int order = Integer.compare(a, b);
			if (a == UNRANKED || b == UNRANKED)
			{
				// Swing reverses the comparator for descending keys. Keep dashes last either way.
				for (RowSorter.SortKey key : sorter.getSortKeys())
				{
					if (key.getColumn() == RANK_COLUMN && key.getSortOrder() == SortOrder.DESCENDING)
					{
						return -order;
					}
				}
			}
			return order;
		});
	}

	private void copyLeaderboard()
	{
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(leaderboard), null);
			copyButton.setText("Copied!");
			Timer reset = new Timer(1500, e -> copyButton.setText("Copy top 10"));
			reset.setRepeats(false);
			reset.start();
		}
		catch (IllegalStateException | SecurityException ex)
		{
			JOptionPane.showMessageDialog(this, "Could not access the clipboard. Please try again.");
		}
	}

	void setGains(WomGains updated)
	{
		boolean changed = !updated.equals(gains);
		gains = updated;
		String error = updated.getHistory().getError();
		statusLabel.setToolTipText(error == null ? COVERAGE_NOTE : error);
		if (changed)
		{
			// The user's chosen column sort survives a refresh.
			rebuild(false);
		}
		else
		{
			refreshStatus();
		}
	}

	/** Keeps the "updated N mins ago" line honest while the window sits open. */
	void refreshStatus()
	{
		statusLabel.setText(WomFormat.gainsStatus(gains, rows.size(), sorter.getViewRowCount(),
			searchField.getText().trim(), System.currentTimeMillis()));
	}

	private WomGainMetric metric()
	{
		return (WomGainMetric) metricCombo.getSelectedItem();
	}

	private void rebuild(boolean resort)
	{
		WomGainMetric metric = metric();
		List<WomGain> all = gains.getHistory().getEntries();
		List<WomGain> ranked = metric.rank(all);

		// The ranked members first, then those who gained only in another measure, unranked.
		List<WomGain> others = new ArrayList<>();
		for (WomGain gain : all)
		{
			if (!metric.hasGain(gain) && WomGainMetric.isActive(gain))
			{
				others.add(gain);
			}
		}
		others.sort(Comparator.comparing(WomGain::getDisplayName, String.CASE_INSENSITIVE_ORDER));

		rows.clear();
		rows.addAll(ranked);
		rows.addAll(others);

		model.setRowCount(0);
		for (int i = 0; i < rows.size(); i++)
		{
			WomGain gain = rows.get(i);
			model.addRow(new Object[]{
				i < ranked.size() ? i + 1 : UNRANKED,
				gain.getDisplayName(),
				gain.getXp(),
				gain.getEhp(),
				gain.getEhb()
			});
		}

		if (resort)
		{
			sorter.setSortKeys(Collections.singletonList(
				new RowSorter.SortKey(FIRST_METRIC_COLUMN + metric.ordinal(), SortOrder.DESCENDING)));
		}

		chart.setData(ranked, metric, emptyChartMessage(metric));
		totalsLabel.setText(all.isEmpty() ? "" : WomFormat.weeklyTotals(all));
		leaderboard = metric.leaderboard(ranked);
		copyButton.setEnabled(!ranked.isEmpty());
		applyFilter();
	}

	private String emptyChartMessage(WomGainMetric metric)
	{
		switch (gains.getHistory().getStatus())
		{
			case UNAVAILABLE:
				return "Could not load weekly gains.";
			case LOADED:
				return "No " + metric + " in the past 7 days.";
			default:
				return "Loading weekly gains…";
		}
	}

	private void applyFilter()
	{
		String query = searchField.getText().trim();
		clearButton.setEnabled(!query.isEmpty());
		sorter.setRowFilter(query.isEmpty()
			? null
			: RowFilter.regexFilter("(?i)" + Pattern.quote(query), NAME_COLUMN));
		refreshStatus();
	}

	private static class RankRenderer extends WomExpandedWindow.IntegerRenderer
	{
		@Override
		protected void setValue(Object value)
		{
			if (value instanceof Integer && (Integer) value == UNRANKED)
			{
				setText("–");
				return;
			}
			super.setValue(value);
		}
	}

	private static DefaultTableModel createModel()
	{
		return new DefaultTableModel(new String[]{"Rank", "Name", "XP gained", "EHP gained", "EHB gained"}, 0)
		{
			@Override
			public boolean isCellEditable(int row, int col)
			{
				return false;
			}

			@Override
			public Class<?> getColumnClass(int col)
			{
				switch (col)
				{
					case RANK_COLUMN: return Integer.class;
					case 2: return Long.class;
					case 3:
					case 4: return Double.class;
					default: return String.class;
				}
			}
		};
	}
}

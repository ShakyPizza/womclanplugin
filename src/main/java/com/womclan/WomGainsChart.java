package com.womclan;

import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Horizontal bars for the week's top ten in one measure. Horizontal because the categories are
 * player names, and one colour because there is one series: length alone carries the comparison.
 */
class WomGainsChart extends JComponent
{
	static final int BARS = 10;

	private static final Color BAR_COLOR = new Color(0xC98500);
	private static final int MIN_ROW = 14;
	private static final int PREFERRED_ROW = 22;
	private static final int MAX_ROW = 28;
	private static final int MAX_BAR = 16;
	private static final int CORNER = 4;
	private static final int PADDING = 6;
	private static final int GAP = 6;

	private List<WomGain> top = new ArrayList<>();
	private WomGainMetric metric = WomGainMetric.XP;
	private String emptyMessage = "";
	private int hoverRow = -1;

	WomGainsChart()
	{
		setOpaque(true);
		setFont(FontManager.getRunescapeSmallFont());
		setMinimumSize(new Dimension(300, BARS * MIN_ROW + 2 * PADDING));
		setPreferredSize(new Dimension(500, BARS * PREFERRED_ROW + 2 * PADDING));
		ToolTipManager.sharedInstance().registerComponent(this);

		MouseAdapter hover = new MouseAdapter()
		{
			@Override
			public void mouseMoved(MouseEvent e)
			{
				setHoverRow(rowAt(e.getY()));
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				setHoverRow(-1);
			}
		};
		addMouseListener(hover);
		addMouseMotionListener(hover);
		WomLinks.install(this, e ->
		{
			int row = rowAt(e.getY());
			return row < 0 ? null : WomLinks.playerUrl(top.get(row).getUsername());
		});
	}

	/** @param ranked members in this measure, biggest first; only the first ten are drawn */
	void setData(List<WomGain> ranked, WomGainMetric metric, String emptyMessage)
	{
		this.top = new ArrayList<>(ranked.subList(0, Math.min(BARS, ranked.size())));
		this.metric = metric;
		this.emptyMessage = emptyMessage;
		setHoverRow(-1);
		repaint();
	}

	private void setHoverRow(int row)
	{
		if (row == hoverRow)
		{
			return;
		}
		hoverRow = row;
		setCursor(Cursor.getPredefinedCursor(row < 0 ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
		repaint();
	}

	/** Rows share the height for ten, so a clan with three gainers does not get three huge bars. */
	private int rowHeight()
	{
		return Math.max(MIN_ROW, Math.min(MAX_ROW, (getHeight() - 2 * PADDING) / BARS));
	}

	private int rowAt(int y)
	{
		int row = y < PADDING ? -1 : (y - PADDING) / rowHeight();
		return row < top.size() ? row : -1;
	}

	@Override
	public String getToolTipText(MouseEvent event)
	{
		int row = rowAt(event.getY());
		if (row < 0)
		{
			return null;
		}
		WomGain gain = top.get(row);
		return "<html><b>" + gain.getDisplayName() + "</b><br>"
			+ "XP +" + WomFormat.integer(gain.getXp()) + "<br>"
			+ "EHP +" + WomGainMetric.EHP.shortValue(gain) + "<br>"
			+ "EHB +" + WomGainMetric.EHB.shortValue(gain) + "<br>"
			+ "<i>Double-click to open on Wise Old Man</i></html>";
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.setColor(ColorScheme.DARKER_GRAY_COLOR);
			g.fillRect(0, 0, getWidth(), getHeight());
			g.setFont(getFont());
			FontMetrics metrics = g.getFontMetrics();

			if (top.isEmpty())
			{
				g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
				g.drawString(emptyMessage,
					Math.max(PADDING, (getWidth() - metrics.stringWidth(emptyMessage)) / 2), getHeight() / 2);
				return;
			}

			paintBars(g, metrics);
		}
		finally
		{
			g.dispose();
		}
	}

	private void paintBars(Graphics2D g, FontMetrics metrics)
	{
		int rankWidth = metrics.stringWidth(BARS + ".");
		int nameWidth = 0;
		int valueWidth = 0;
		for (WomGain gain : top)
		{
			nameWidth = Math.max(nameWidth, metrics.stringWidth(gain.getDisplayName()));
			valueWidth = Math.max(valueWidth, metrics.stringWidth("+" + metric.shortValue(gain)));
		}
		nameWidth = Math.min(nameWidth, getWidth() / 3);

		int nameX = PADDING + rankWidth + GAP;
		int baseline = nameX + nameWidth + GAP;
		int longest = Math.max(1, getWidth() - baseline - GAP - valueWidth - PADDING);
		double max = metric.value(top.get(0));
		int rowHeight = rowHeight();
		int barHeight = Math.min(MAX_BAR, rowHeight - CORNER);

		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		for (int i = 0; i < top.size(); i++)
		{
			WomGain gain = top.get(i);
			int rowY = PADDING + i * rowHeight;
			if (i == hoverRow)
			{
				g.setColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
				g.fillRect(0, rowY, getWidth(), rowHeight);
			}

			int textY = rowY + (rowHeight - metrics.getHeight()) / 2 + metrics.getAscent();
			String rank = (i + 1) + ".";
			g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
			g.drawString(rank, PADDING + rankWidth - metrics.stringWidth(rank), textY);
			g.setColor(Color.WHITE);
			g.drawString(clip(gain.getDisplayName(), metrics, nameWidth), nameX, textY);

			int width = Math.max(2, (int) Math.round(longest * (metric.value(gain) / max)));
			int barY = rowY + (rowHeight - barHeight) / 2;
			g.setColor(BAR_COLOR);
			// Rounded at the data end, square where it meets the baseline.
			g.fillRoundRect(baseline, barY, width, barHeight, 2 * CORNER, 2 * CORNER);
			g.fillRect(baseline, barY, Math.min(CORNER, width), barHeight);

			g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
			g.drawString("+" + metric.shortValue(gain), baseline + width + GAP, textY);
		}

		g.setColor(ColorScheme.MEDIUM_GRAY_COLOR);
		g.drawLine(baseline - 1, PADDING, baseline - 1, PADDING + top.size() * rowHeight);
	}

	private static String clip(String text, FontMetrics metrics, int width)
	{
		if (metrics.stringWidth(text) <= width)
		{
			return text;
		}
		int length = text.length();
		while (length > 0 && metrics.stringWidth(text.substring(0, length) + "…") > width)
		{
			length--;
		}
		return text.substring(0, length) + "…";
	}
}

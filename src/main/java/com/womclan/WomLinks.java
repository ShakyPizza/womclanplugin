package com.womclan;

import net.runelite.client.util.LinkBrowser;
import okhttp3.HttpUrl;

import javax.swing.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Function;

/** Addresses on the Wise Old Man website, and the one gesture that opens them. */
final class WomLinks
{
	static final String OPEN_LABEL = "Open on Wise Old Man";

	private static final String SITE = "https://wiseoldman.net";

	private WomLinks()
	{
	}

	static String groupUrl(int groupId)
	{
		return SITE + "/groups/" + groupId;
	}

	static String playerUrl(String username)
	{
		// Names contain spaces, so the segment has to be encoded rather than concatenated.
		return HttpUrl.parse(SITE).newBuilder()
			.addPathSegment("players")
			.addPathSegment(username)
			.build()
			.toString();
	}

	/**
	 * Gives a component the plugin's link gesture: double-click opens, right-click offers the same
	 * from a menu. A single click stays free for selecting.
	 *
	 * @param urlAt the address under the pointer, or null where there is nothing to open. It may
	 *              also select what it found, so the menu visibly belongs to that item.
	 */
	static void install(JComponent component, Function<MouseEvent, String> urlAt)
	{
		component.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				showMenu(e);
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				// Windows raises the popup trigger on release rather than on press.
				showMenu(e);
			}

			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2)
				{
					String url = urlAt.apply(e);
					if (url != null)
					{
						LinkBrowser.browse(url);
					}
				}
			}

			private void showMenu(MouseEvent e)
			{
				if (!e.isPopupTrigger())
				{
					return;
				}
				String url = urlAt.apply(e);
				if (url == null)
				{
					return;
				}
				JMenuItem open = new JMenuItem(OPEN_LABEL);
				open.addActionListener(action -> LinkBrowser.browse(url));
				JPopupMenu menu = new JPopupMenu();
				menu.add(open);
				menu.show(component, e.getX(), e.getY());
			}
		});
	}

	/** The link gesture for a table row, whatever order or filter the table is showing. */
	static void installOnRows(JTable table, Function<Integer, String> usernameForModelRow)
	{
		install(table, e ->
		{
			int viewRow = table.rowAtPoint(e.getPoint());
			if (viewRow < 0)
			{
				return null;
			}
			table.setRowSelectionInterval(viewRow, viewRow);
			return playerUrl(usernameForModelRow.apply(table.convertRowIndexToModel(viewRow)));
		});
	}
}

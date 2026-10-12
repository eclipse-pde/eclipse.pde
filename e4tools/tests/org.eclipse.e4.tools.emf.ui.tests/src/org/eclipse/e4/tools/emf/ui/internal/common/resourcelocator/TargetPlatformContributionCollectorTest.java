/*******************************************************************************
 * Copyright (c) 2026 vogella GmbH and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 ******************************************************************************/

package org.eclipse.e4.tools.emf.ui.internal.common.resourcelocator;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.e4.tools.emf.ui.common.IClassContributionProvider.ContributionData;
import org.eclipse.e4.tools.emf.ui.common.IClassContributionProvider.ContributionResultHandler;
import org.eclipse.e4.tools.emf.ui.common.IClassContributionProvider.Filter;
import org.junit.jupiter.api.Test;

public class TargetPlatformContributionCollectorTest {

	@Test
	public void testCancelledSearchDoesNotStopOtherSearch() {
		TargetPlatformContributionCollector collector = TargetPlatformClassContributionCollector.getInstance();
		collector.findContributions(createFilter(), ignoringHandler());
		collector.cacheEntry.clear();
		for (int i = 0; i < 2; i++) {
			TargetPlatformContributionCollector.Entry entry = new TargetPlatformContributionCollector.Entry();
			entry.name = "Sample" + i; //$NON-NLS-1$
			entry.path = ""; //$NON-NLS-1$
			entry.installLocation = "location"; //$NON-NLS-1$
			entry.bundleSymName = "bundle"; //$NON-NLS-1$
			collector.cacheEntry.add(entry);
		}
		Filter cancelled = createFilter();
		cancelled.getProgressMonitor().setCanceled(true);
		List<Integer> hints = new ArrayList<>();

		collector.findContributions(createFilter(), new ContributionResultHandler() {
			@Override
			public void result(ContributionData data) {
				collector.findContributions(cancelled, ignoringHandler());
			}

			@Override
			public void moreResults(int hint, Filter filter) {
				hints.add(hint);
			}
		});

		assertEquals(List.of(0), hints);
	}

	private static Filter createFilter() {
		Filter filter = new Filter(null, "Sample"); //$NON-NLS-1$
		filter.setProgressMonitor(new NullProgressMonitor());
		return filter;
	}

	private static ContributionResultHandler ignoringHandler() {
		return new ContributionResultHandler() {
			@Override
			public void result(ContributionData data) {
				// not of interest
			}

			@Override
			public void moreResults(int hint, Filter filter) {
				// not of interest
			}
		};
	}
}

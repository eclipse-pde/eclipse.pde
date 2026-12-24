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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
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

	@Test
	public void testSearchWaitsForRunningIndex() throws InterruptedException {
		TargetPlatformContributionCollector collector = TargetPlatformClassContributionCollector.getInstance();
		CountDownLatch release = new CountDownLatch(1);
		Job index = new Job("index") { //$NON-NLS-1$
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					release.await();
				} catch (InterruptedException e) {
					return Status.CANCEL_STATUS;
				}
				collector.cacheEntry.add(createEntry("Sample1")); //$NON-NLS-1$
				return Status.OK_STATUS;
			}
		};
		synchronized (collector) {
			collector.clearModelCache();
			collector.cacheEntry.add(createEntry("Sample0")); //$NON-NLS-1$
			collector.indexJob = index;
		}
		index.schedule();
		List<String> found = new CopyOnWriteArrayList<>();
		Thread search = new Thread(() -> collector.findContributions(createFilter(), new ContributionResultHandler() {
			@Override
			public void result(ContributionData data) {
				found.add(data.className);
			}

			@Override
			public void moreResults(int hint, Filter filter) {
				// not of interest
			}
		}));
		try {
			search.start();
			search.join(500);
			release.countDown();
			search.join(10_000);
			assertEquals(List.of("Sample0", "Sample1"), found); //$NON-NLS-1$ //$NON-NLS-2$
		} finally {
			release.countDown();
			collector.clearModelCache();
		}
	}

	private static TargetPlatformContributionCollector.Entry createEntry(String name) {
		TargetPlatformContributionCollector.Entry entry = new TargetPlatformContributionCollector.Entry();
		entry.name = name;
		entry.path = ""; //$NON-NLS-1$
		entry.installLocation = "location"; //$NON-NLS-1$
		entry.bundleSymName = "bundle"; //$NON-NLS-1$
		return entry;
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

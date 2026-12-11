/*******************************************************************************
 * Copyright (c) 2026 Lars Vogel and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Lars Vogel - initial API and implementation
 *******************************************************************************/
package org.eclipse.pde.ui.tests.launcher;

import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.debug.ui.ILaunchConfigurationTab;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.PluginModelManager;
import org.eclipse.pde.ui.launcher.BundlesTab;
import org.eclipse.pde.ui.launcher.MainTab;
import org.eclipse.pde.ui.tests.util.ConcurrencyUtil;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.Test;

/**
 * Verifies that creating a launch tab keeps the UI responsive while the target
 * platform is being resolved.
 */
public class LaunchTabModelWaitTest {

	private static final long TIMEOUT_MS = 15_000;

	@Test
	public void testMainTabKeepsUiResponsive() throws Exception {
		assertUiResponsiveWhileResolving(new MainTab());
	}

	@Test
	public void testBundlesTabKeepsUiResponsive() throws Exception {
		assertUiResponsiveWhileResolving(new BundlesTab());
	}

	private static void assertUiResponsiveWhileResolving(ILaunchConfigurationTab tab) throws Exception {
		PluginModelManager manager = PDECore.getDefault().getModelManager();
		manager.getAllModels();
		Object entriesLock = ConcurrencyUtil.readLock(manager, "fEntriesSynchronizer"); //$NON-NLS-1$
		Field entries = PluginModelManager.class.getDeclaredField("fEntries"); //$NON-NLS-1$
		entries.setAccessible(true);

		CountDownLatch resolving = new CountDownLatch(1);
		CountDownLatch uiEventProcessed = new CountDownLatch(1);
		AtomicBoolean processedInTime = new AtomicBoolean();
		Thread resolver = new Thread(() -> {
			synchronized (entriesLock) {
				try {
					entries.set(manager, null);
					resolving.countDown();
					processedInTime.set(uiEventProcessed.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
				} catch (IllegalAccessException | InterruptedException e) {
					throw new IllegalStateException(e);
				}
			}
		}, "target resolution"); //$NON-NLS-1$
		resolver.start();
		assertTrue(resolving.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));

		Shell shell = new Shell();
		try {
			Display.getCurrent().asyncExec(uiEventProcessed::countDown);
			tab.createControl(shell);
			resolver.join();
			assertTrue("UI events were not processed while waiting for the models", processedInTime.get()); //$NON-NLS-1$
		} finally {
			uiEventProcessed.countDown();
			resolver.join();
			tab.dispose();
			shell.dispose();
			manager.getAllModels();
		}
	}
}

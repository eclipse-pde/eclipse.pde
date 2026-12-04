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
package org.eclipse.pde.internal.ui.launcher;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.CountDownLatch;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.PluginModelManager;
import org.eclipse.pde.internal.ui.PDEUIMessages;
import org.eclipse.swt.widgets.Display;

/**
 * Lets launch tabs wait for the plug-in models without freezing the UI while
 * the target platform is resolved.
 */
public final class PluginModelsWait {

	private PluginModelsWait() {
	}

	/** Has to be called on the UI thread, before the plug-in models are queried. */
	public static void await() {
		PluginModelManager manager = PDECore.getDefault().getModelManager();
		if (manager.isInitialized()) {
			return;
		}
		try {
			// the workbench progress service stays invisible while the launch dialog opens
			new ProgressMonitorDialog(Display.getCurrent().getActiveShell()).run(true, false, monitor -> {
				monitor.beginTask(PDEUIMessages.PluginModelsWait_waiting, IProgressMonitor.UNKNOWN);
				CountDownLatch done = new CountDownLatch(1);
				manager.initializeInBackground(done::countDown);
				done.await();
			});
		} catch (InvocationTargetException e) {
			ILog.get().error("Waiting for the plug-in models failed", e.getCause()); //$NON-NLS-1$
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}

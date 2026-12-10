/*******************************************************************************
 *  Copyright (c) 2026 vogella GmbH and others.
 *
 *  This program and the accompanying materials
 *  are made available under the terms of the Eclipse Public License 2.0
 *  which accompanies this distribution, and is available at
 *  https://www.eclipse.org/legal/epl-2.0/
 *
 *  SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.pde.ui.tests.search;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.pde.core.plugin.IPluginModelBase;
import org.eclipse.pde.core.plugin.PluginRegistry;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.SearchablePluginsManager;
import org.eclipse.pde.ui.tests.util.ProjectUtils;
import org.eclipse.pde.ui.tests.util.TargetPlatformUtil;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TestRule;

public class SearchablePluginsManagerTest {

	@ClassRule
	public static final TestRule RESTORE_TARGET_DEFINITION = TargetPlatformUtil.RESTORE_CURRENT_TARGET_DEFINITION_AFTER;
	@ClassRule
	public static final TestRule CLEAR_WORKSPACE = ProjectUtils.DELETE_ALL_WORKSPACE_PROJECTS_BEFORE_AND_AFTER;

	private static final String PLUGIN_ID = "org.eclipse.core.runtime";
	private static final String OTHER_PLUGIN_ID = "org.eclipse.core.jobs";

	@BeforeClass
	public static void setupTarget() throws Exception {
		TargetPlatformUtil.setRunningPlatformAsTarget();
	}

	@Test
	public void testAddToJavaSearchDuringResourceChangeNotification() throws Exception {
		SearchablePluginsManager manager = PDECore.getDefault().getSearchablePluginsManager();
		IProject proxy = manager.createProxyProject(null);
		IPluginModelBase model = PluginRegistry.findModel(PLUGIN_ID);
		IPluginModelBase other = PluginRegistry.findModel(OTHER_PLUGIN_ID);
		assertNotNull(model);
		assertNotNull(other);
		manager.removeFromJavaSearch(new IPluginModelBase[] { model });
		manager.addToJavaSearch(new IPluginModelBase[] { other });

		List<IStatus> errors = new CopyOnWriteArrayList<>();
		ILogListener logListener = (status, plugin) -> {
			if (status.getSeverity() == IStatus.ERROR) {
				errors.add(status);
			}
		};
		IResourceChangeListener resourceListener = new IResourceChangeListener() {
			@Override
			public void resourceChanged(IResourceChangeEvent event) {
				ResourcesPlugin.getWorkspace().removeResourceChangeListener(this);
				// a burst of changes reschedules the pending save
				manager.addToJavaSearch(new IPluginModelBase[] { model });
				manager.removeFromJavaSearch(new IPluginModelBase[] { other });
			}
		};
		IWorkspace workspace = ResourcesPlugin.getWorkspace();
		Platform.addLogListener(logListener);
		workspace.addResourceChangeListener(resourceListener, IResourceChangeEvent.POST_CHANGE);
		try {
			workspace.getRoot().getProject("trigger").create(null);

			IFile searchable = proxy.getFile(".searchable");
			long deadline = System.currentTimeMillis() + 10_000;
			while (!isSaved(searchable) && System.currentTimeMillis() < deadline) {
				Thread.sleep(50);
			}
			assertTrue("plug-ins not saved to " + searchable, isSaved(searchable));
			assertTrue("unexpected errors: " + errors, errors.isEmpty());
		} finally {
			workspace.removeResourceChangeListener(resourceListener);
			Platform.removeLogListener(logListener);
			manager.removeFromJavaSearch(new IPluginModelBase[] { model, other });
		}
	}

	private static boolean isSaved(IFile searchable) throws Exception {
		String content = readContent(searchable);
		return content.contains(PLUGIN_ID) && !content.contains(OTHER_PLUGIN_ID);
	}

	private static String readContent(IFile file) throws Exception {
		file.refreshLocal(0, null);
		if (!file.exists()) {
			return "";
		}
		try (InputStream in = file.getContents(true)) {
			return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
		}
	}
}

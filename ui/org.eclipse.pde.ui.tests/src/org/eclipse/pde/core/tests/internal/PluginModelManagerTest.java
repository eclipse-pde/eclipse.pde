/*******************************************************************************
 *  Copyright (c) 2026 Lars Vogel and others.
 *
 *  This program and the accompanying materials
 *  are made available under the terms of the Eclipse Public License 2.0
 *  which accompanies this distribution, and is available at
 *  https://www.eclipse.org/legal/epl-2.0/
 *
 *  SPDX-License-Identifier: EPL-2.0
 *
 *  Contributors:
 *     Lars Vogel - initial API and implementation
 *******************************************************************************/
package org.eclipse.pde.core.tests.internal;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.pde.core.IModel;
import org.eclipse.pde.core.IModelProviderEvent;
import org.eclipse.pde.core.plugin.IPluginModelBase;
import org.eclipse.pde.core.plugin.PluginRegistry;
import org.eclipse.pde.internal.core.ClasspathComputer;
import org.eclipse.pde.internal.core.ModelProviderEvent;
import org.eclipse.pde.internal.core.PluginModelManager;
import org.eclipse.pde.internal.core.bundle.BundlePluginModel;
import org.eclipse.pde.internal.core.bundle.WorkspaceBundleModel;
import org.eclipse.pde.internal.core.project.PDEProject;
import org.eclipse.pde.ui.tests.util.ProjectUtils;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;
import org.osgi.framework.Constants;

/**
 * Tests that a workspace plug-in that is reported as added although the table
 * already contains it, stays visible to the plug-ins that require it. This
 * happens if the table is initialized while projects are being imported.
 */
public class PluginModelManagerTest {

	@ClassRule
	public static final TestRule CLEAR_WORKSPACE = ProjectUtils.DELETE_ALL_WORKSPACE_PROJECTS_BEFORE_AND_AFTER;
	@Rule
	public final TestRule deleteCreatedProjects = ProjectUtils.DELETE_CREATED_WORKSPACE_PROJECTS_AFTER;

	private final PluginModelManager manager = PluginModelManager.getInstance();
	private IProject server;
	private IProject client;

	@Before
	public void createProjects() throws Exception {
		manager.getState();
		server = ProjectUtils.createPluginProject("test.server", "1.0.0");
		client = ProjectUtils.createPluginProject("test.client", "1.0.0",
				Map.of(Constants.REQUIRE_BUNDLE, "test.server"));
		assertClientSeesServerOnce();
	}

	@Test
	public void testSameModelAddedAgain() throws Exception {
		IPluginModelBase model = PluginRegistry.findModel(server);

		fireEvent(IModelProviderEvent.MODELS_ADDED, model);

		assertClientSeesServerOnce();
	}

	@Test
	public void testNewModelOfKnownProjectAdded() throws Exception {
		IPluginModelBase knownModel = PluginRegistry.findModel(server);
		WorkspaceBundleModel bundleModel = new WorkspaceBundleModel(PDEProject.getManifest(server));
		bundleModel.load();
		BundlePluginModel newModel = new BundlePluginModel();
		newModel.setBundleModel(bundleModel);
		newModel.setEnabled(true);

		fireEvent(IModelProviderEvent.MODELS_ADDED, newModel);
		try {
			fireEvent(IModelProviderEvent.MODELS_CHANGED, knownModel);

			assertClientSeesServerOnce();
		} finally {
			fireEvent(IModelProviderEvent.MODELS_REMOVED, newModel);
		}
	}

	private void fireEvent(int type, IModel model) {
		IModel[] models = { model };
		manager.modelsChanged(new ModelProviderEvent(this, type, //
				type == IModelProviderEvent.MODELS_ADDED ? models : null,
				type == IModelProviderEvent.MODELS_REMOVED ? models : null,
				type == IModelProviderEvent.MODELS_CHANGED ? models : null));
	}

	private void assertClientSeesServerOnce() throws Exception {
		IClasspathEntry[] classpath = ClasspathComputer.computeClasspathEntries(PluginRegistry.findModel(client),
				client);
		assertEquals(List.of(server.getFullPath()), Arrays.stream(classpath)
				.filter(e -> e.getEntryKind() == IClasspathEntry.CPE_PROJECT).map(IClasspathEntry::getPath).toList());
		assertEquals(1, manager.getState().getState().getBundles("test.server").length);
	}
}

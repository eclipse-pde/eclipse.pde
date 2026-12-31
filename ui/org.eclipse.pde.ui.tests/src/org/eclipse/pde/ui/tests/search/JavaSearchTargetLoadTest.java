/*******************************************************************************
 * Copyright (c) 2026 Vector Informatik GmbH and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.pde.ui.tests.search;

import static org.eclipse.pde.ui.tests.util.TargetPlatformUtil.bundle;
import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.pde.core.plugin.PluginRegistry;
import org.eclipse.pde.core.target.NameVersionDescriptor;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.SearchablePluginsManager;
import org.eclipse.pde.internal.ui.IPreferenceConstants;
import org.eclipse.pde.internal.ui.PDEPlugin;
import org.eclipse.pde.ui.tests.util.ProjectUtils;
import org.eclipse.pde.ui.tests.util.TargetPlatformUtil;
import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.rules.TestRule;

public class JavaSearchTargetLoadTest {

	@ClassRule
	public static final TestRule RESTORE_TARGET_DEFINITION = TargetPlatformUtil.RESTORE_CURRENT_TARGET_DEFINITION_AFTER;
	@ClassRule
	public static final TestRule CLEAR_WORKSPACE = ProjectUtils.DELETE_ALL_WORKSPACE_PROJECTS_BEFORE_AND_AFTER;

	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();

	private final IPreferenceStore preferences = PDEPlugin.getDefault().getPreferenceStore();
	private final SearchablePluginsManager manager = PDECore.getDefault().getSearchablePluginsManager();

	@Before
	public void loadInitialTarget() throws Exception {
		manager.removeAllFromJavaSearch();
		loadTarget("initial", bundle("updated", "1.0.0"), bundle("removed", "1.0.0"));
	}

	@After
	public void restoreJavaSearch() {
		preferences.setToDefault(IPreferenceConstants.ADD_TO_JAVA_SEARCH);
		manager.removeAllFromJavaSearch();
	}

	@Test
	public void testTargetLoadUpdatesJavaSearchIfOptionIsOn() throws Exception {
		manager.addToJavaSearch(PluginRegistry.getExternalModels());
		assertJavaSearchContains("removed_1.0.0.jar", "updated_1.0.0.jar");
		preferences.setValue(IPreferenceConstants.ADD_TO_JAVA_SEARCH, true);

		loadTarget("next", bundle("updated", "2.0.0"), bundle("added", "1.0.0"));

		assertJavaSearchContains("added_1.0.0.jar", "updated_2.0.0.jar");
	}

	@Test
	public void testReloadOfSameTargetUpdatesJavaSearchIfOptionIsOn() throws Exception {
		preferences.setValue(IPreferenceConstants.ADD_TO_JAVA_SEARCH, true);

		TargetPlatformUtil.loadAndSetTarget(TargetPlatformUtil.TPS.getWorkspaceTargetDefinition());

		assertJavaSearchContains("removed_1.0.0.jar", "updated_1.0.0.jar");
	}

	@Test
	public void testLoadingNoTargetClearsJavaSearchIfOptionIsOn() throws Exception {
		manager.addToJavaSearch(PluginRegistry.getExternalModels());
		assertJavaSearchContains("removed_1.0.0.jar", "updated_1.0.0.jar");
		preferences.setValue(IPreferenceConstants.ADD_TO_JAVA_SEARCH, true);

		TargetPlatformUtil.loadAndSetTarget(null);

		assertJavaSearchContains();
	}

	@Test
	public void testTargetLoadLeavesJavaSearchAloneIfOptionIsOff() throws Exception {
		loadTarget("next", bundle("updated", "2.0.0"), bundle("added", "1.0.0"));

		assertJavaSearchContains();
	}

	@SafeVarargs
	private void loadTarget(String name, Map.Entry<NameVersionDescriptor, Map<String, String>>... bundles)
			throws Exception {
		TargetPlatformUtil.setDummyBundlesAsTarget(Map.ofEntries(bundles), List.of(),
				folder.getRoot().toPath().resolve(name));
	}

	private void assertJavaSearchContains(String... jars) throws Exception {
		List<String> expected = List.of(jars);
		long deadline = System.currentTimeMillis() + 10_000;
		while (!expected.equals(getJarsInJavaSearch()) && System.currentTimeMillis() < deadline) {
			Thread.sleep(50);
		}
		assertEquals(expected, getJarsInJavaSearch());
	}

	private List<String> getJarsInJavaSearch() throws CoreException {
		IJavaProject proxyProject = manager.getProxyProject();
		if (proxyProject == null) {
			return List.of();
		}
		IClasspathEntry[] entries = JavaCore.getClasspathContainer(PDECore.JAVA_SEARCH_CONTAINER_PATH, proxyProject)
				.getClasspathEntries();
		return Stream.of(entries).map(entry -> entry.getPath().lastSegment()).sorted().toList();
	}
}

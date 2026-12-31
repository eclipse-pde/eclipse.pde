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
package org.eclipse.pde.ui.tests.preferences;

import static org.eclipse.pde.ui.tests.util.TargetPlatformUtil.bundle;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.eclipse.pde.core.plugin.PluginRegistry;
import org.eclipse.pde.core.target.ITargetDefinition;
import org.eclipse.pde.core.target.TargetBundle;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.SearchablePluginsManager;
import org.eclipse.pde.internal.ui.preferences.AddToJavaSearchJob;
import org.eclipse.pde.ui.tests.util.ProjectUtils;
import org.eclipse.pde.ui.tests.util.TargetPlatformUtil;
import org.junit.After;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.rules.TestRule;

public class AddToJavaSearchJobTest {

	@ClassRule
	public static final TestRule RESTORE_TARGET_DEFINITION = TargetPlatformUtil.RESTORE_CURRENT_TARGET_DEFINITION_AFTER;
	@ClassRule
	public static final TestRule CLEAR_WORKSPACE = ProjectUtils.DELETE_ALL_WORKSPACE_PROJECTS_BEFORE_AND_AFTER;

	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();

	private final SearchablePluginsManager manager = PDECore.getDefault().getSearchablePluginsManager();

	@After
	public void clearJavaSearch() {
		manager.removeAllFromJavaSearch();
	}

	@Test
	public void testJavaSearchKeepsItsContentUntilPluginsOfTargetAreCollected() throws Exception {
		TargetPlatformUtil.setDummyBundlesAsTarget(
				Map.ofEntries(bundle("kept", "1.0.0"), bundle("removed", "1.0.0")), List.of(),
				folder.getRoot().toPath());
		manager.addToJavaSearch(PluginRegistry.getExternalModels());
		assertTrue(manager.isInJavaSearch("kept"));
		assertTrue(manager.isInJavaSearch("removed"));

		CompletableFuture<Boolean> searchableWhileCollecting = new CompletableFuture<>();
		AddToJavaSearchJob.synchWithTarget(targetWithOnly("kept",
				() -> searchableWhileCollecting.complete(manager.isInJavaSearch("kept"))));

		assertTrue(searchableWhileCollecting.get(10, TimeUnit.SECONDS));
		waitUntilJavaSearchContains("kept", "removed");
	}

	private static ITargetDefinition targetWithOnly(String bundle, Runnable onGetBundles) throws Exception {
		ITargetDefinition target = TargetPlatformUtil.TPS.getWorkspaceTargetDefinition();
		return (ITargetDefinition) Proxy.newProxyInstance(AddToJavaSearchJobTest.class.getClassLoader(),
				new Class<?>[] { ITargetDefinition.class }, (proxy, method, args) -> {
					if (!method.getName().equals("getBundles")) {
						return method.invoke(target, args);
					}
					onGetBundles.run();
					return Stream.of(target.getBundles())
							.filter(b -> bundle.equals(b.getBundleInfo().getSymbolicName()))
							.toArray(TargetBundle[]::new);
				});
	}

	private void waitUntilJavaSearchContains(String expected, String unexpected) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 10_000;
		while (!(manager.isInJavaSearch(expected) && !manager.isInJavaSearch(unexpected))
				&& System.currentTimeMillis() < deadline) {
			Thread.sleep(50);
		}
		assertTrue(manager.isInJavaSearch(expected));
		assertFalse(manager.isInJavaSearch(unexpected));
	}
}

/*******************************************************************************
 * Copyright (c) 2019 Red Hat Inc. and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.pde.ui.tests.target;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Platform;
import org.eclipse.equinox.simpleconfigurator.manipulator.SimpleConfiguratorManipulator;
import org.eclipse.osgi.service.datalocation.Location;
import org.eclipse.pde.core.target.ITargetDefinition;
import org.eclipse.pde.internal.core.target.ProfileBundleContainer;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceRegistration;

public class ProfileContainerTests extends AbstractTargetTest {

	private static final String IGNORE_USER_CONFIGURATION = "eclipse.ignoreUserConfiguration";
	private static final String SHARED_BUNDLE = "org.eclipse.core.runtime";
	private static final String USER_BUNDLE = "org.eclipse.core.jobs";

	@Rule
	public final TemporaryFolder tempFolder = new TemporaryFolder();

	@Test
	public void testDefaultTargetUsesUserConfiguration() throws Exception {
		Path shared = createConfigurationArea("shared", SHARED_BUNDLE);
		Path user = createConfigurationArea("user", USER_BUNDLE);

		assertEquals(List.of(USER_BUNDLE), resolveDefaultTarget(user, shared, false));
	}

	@Test
	public void testDefaultTargetUsesSharedConfigurationIfUserConfigurationIsIgnored() throws Exception {
		Path shared = createConfigurationArea("shared", SHARED_BUNDLE);
		Path user = createConfigurationArea("user", USER_BUNDLE);

		assertEquals(List.of(SHARED_BUNDLE), resolveDefaultTarget(user, shared, true));
	}

	@Test
	public void testDefaultTargetUsesSharedConfigurationIfUserConfigurationHasNoBundles() throws Exception {
		Path shared = createConfigurationArea("shared", SHARED_BUNDLE);
		Path user = tempFolder.newFolder("user").toPath();

		assertEquals(List.of(SHARED_BUNDLE), resolveDefaultTarget(user, shared, false));
	}

	private Path createConfigurationArea(String name, String bundleName) throws Exception {
		Path area = tempFolder.newFolder(name).toPath();
		Path bundlesInfo = area.resolve(SimpleConfiguratorManipulator.BUNDLES_INFO_PATH);
		Files.createDirectories(bundlesInfo.getParent());
		Bundle bundle = Platform.getBundle(bundleName);
		File location = FileLocator.getBundleFileLocation(bundle).orElseThrow();
		Files.writeString(bundlesInfo, "#version=1\n" + String.join(",", bundleName, bundle.getVersion().toString(),
				location.toURI().toString(), "4", "false") + "\n");
		return area;
	}

	private List<String> resolveDefaultTarget(Path userArea, Path sharedArea, boolean ignoreUserConfiguration)
			throws Exception {
		Location running = Platform.getConfigurationLocation();
		Location shared = running.createLocation(null, toURL(sharedArea), true);
		Location user = running.createLocation(shared, toURL(userArea), false);
		BundleContext context = FrameworkUtil.getBundle(getClass()).getBundleContext();
		String oldValue = System.getProperty(IGNORE_USER_CONFIGURATION);
		ServiceRegistration<Location> registration = context.registerService(Location.class, user, FrameworkUtil
				.asDictionary(Map.of("type", "osgi.configuration.area", Constants.SERVICE_RANKING, Integer.MAX_VALUE)));
		try {
			System.setProperty(IGNORE_USER_CONFIGURATION, Boolean.toString(ignoreUserConfiguration));
			ITargetDefinition target = getTargetService().newDefaultTarget();
			target.resolve(new NullProgressMonitor());
			return Arrays.stream(target.getBundles()).map(b -> b.getBundleInfo().getSymbolicName()).toList();
		} finally {
			registration.unregister();
			if (oldValue == null) {
				System.clearProperty(IGNORE_USER_CONFIGURATION);
			} else {
				System.setProperty(IGNORE_USER_CONFIGURATION, oldValue);
			}
		}
	}

	private static URL toURL(Path directory) throws Exception {
		return directory.toUri().toURL();
	}

	@Test
	public void testBundleResolutionWithConfigIni() {
		File bundlesInfo = new File(new ProfileBundleContainer("${eclipse.home}", null).getConfigurationLocation(),
				SimpleConfiguratorManipulator.BUNDLES_INFO_PATH);
		Assume.assumeFalse("Skip test when using regular p2 configurator", bundlesInfo.isFile());
		ITargetDefinition defaultDefinition = getTargetService().newDefaultTarget();
		defaultDefinition.resolve(new NullProgressMonitor());
		assertTrue(defaultDefinition.getBundles().length > 10);
	}

	@Test
	public void testParseBundleInfoFromConfigIni() {

		Properties configIni = new Properties();
		configIni.put("osgi.bundles", absoluteFile("plugins/some.bundle").toURI() + ","//
				+ "reference:" + absoluteFile("plugins/some.bundle_startlevel").toURI() + "@1:start");

		Collection<File> parsedBundles = ProfileBundleContainer.parseBundlesFromConfigIni(configIni, new File("."));
		assertEquals(Arrays.asList( //
				absoluteFile("plugins/some.bundle"), //
				absoluteFile("plugins/some.bundle_startlevel")), //
				parsedBundles);
	}

	@Test
	public void testParseBundleInfoFromConfigIni_relative() {
		Properties configIni = new Properties();
		configIni.put("osgi.bundles", "reference:file:plugins/some.bundle," //
				+ "reference:file:plugins/some.bundle_startlevel@1:start," //
				+ "reference:" + absoluteFile("absolute.bundle").toURI());

		Collection<File> parsedBundles = ProfileBundleContainer.parseBundlesFromConfigIni(configIni, new File("."));
		assertEquals(Arrays.asList( //
				new File("plugins/some.bundle"), //
				new File("plugins/some.bundle_startlevel"), //
				absoluteFile("absolute.bundle")), //
				parsedBundles);
	}

	@Test
	public void testParseBundleInfoFromConfigIni_relativeToFramework() {
		Properties configIni = new Properties();
		configIni.put("osgi.bundles", "reference:file:some.bundle," //
				+ "reference:file:some.bundle_startlevel@1:start," //
				+ "reference:" + absoluteFile("absolute.bundle").toURI());
		configIni.put("osgi.framework", "file:plugins/o.e.osgi.jar");

		Collection<File> parsedBundles = ProfileBundleContainer.parseBundlesFromConfigIni(configIni, new File("/home"));
		assertEquals(Arrays.asList( //
				new File("/home/plugins/o.e.osgi.jar"), //
				new File("/home/plugins/some.bundle"), //
				new File("/home/plugins/some.bundle_startlevel"), //
				absoluteFile("absolute.bundle")), //
				parsedBundles);
	}

	@Test
	public void testParseBundleInfoFromConfigIni_relativeToAbsoluteFramework() {
		Properties configIni = new Properties();
		configIni.put("osgi.bundles", "reference:file:some.bundle," //
				+ "reference:file:some.bundle_startlevel@1:start");
		configIni.put("osgi.framework", absoluteFile("plugins/o.e.osgi.jar").toURI().toString());

		Collection<File> parsedBundles = ProfileBundleContainer.parseBundlesFromConfigIni(configIni, new File("/home"));
		assertEquals(Arrays.asList( //
				absoluteFile("plugins/o.e.osgi.jar"), //
				absoluteFile("plugins/some.bundle"), //
				absoluteFile("plugins/some.bundle_startlevel")), //
				parsedBundles);
	}

	private static File absoluteFile(String path) {
		return new File(path).getAbsoluteFile();
	}
}

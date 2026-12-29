/*******************************************************************************
 * Copyright (c) 2005, 2023 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *******************************************************************************/
package org.eclipse.pde.ui.tests;

import org.eclipse.pde.core.tests.internal.AllPDECoreTests;
import org.eclipse.pde.core.tests.internal.classpath.BundleClasspathEntryCacheTest;
import org.eclipse.pde.core.tests.internal.classpath.ChainedReexportClasspathTest;
import org.eclipse.pde.core.tests.internal.classpath.ClasspathResolutionTest;
import org.eclipse.pde.core.tests.internal.classpath.ClasspathResolutionTest2;
import org.eclipse.pde.core.tests.internal.classpath.CyclicReexportClasspathTest;
import org.eclipse.pde.core.tests.internal.core.builders.BundleErrorReporterTest;
import org.eclipse.pde.core.tests.internal.util.PDESchemaHelperTest;
import org.eclipse.pde.core.tests.internal.util.VMUtilTest;
import org.eclipse.pde.ui.tests.build.properties.AllValidatorTests;
import org.eclipse.pde.ui.tests.classpathcontributor.ClasspathContributorTest;
import org.eclipse.pde.ui.tests.classpathresolver.ClasspathResolverTest;
import org.eclipse.pde.ui.tests.classpathupdater.ClasspathUpdaterTest;
import org.eclipse.pde.ui.tests.editor.PreferencesSectionTest;
import org.eclipse.pde.ui.tests.editor.ProductInfoSectionTest;
import org.eclipse.pde.ui.tests.ee.ExportBundleTests;
import org.eclipse.pde.ui.tests.imports.AllImportTests;
import org.eclipse.pde.ui.tests.launcher.AllLauncherTests;
import org.eclipse.pde.ui.tests.model.bundle.AllBundleModelTests;
import org.eclipse.pde.ui.tests.model.plugin.ExternalPluginModelBaseTest;
import org.eclipse.pde.ui.tests.model.schema.ExtensionInspectorTest;
import org.eclipse.pde.ui.tests.model.xml.AllXMLModelTests;
import org.eclipse.pde.ui.tests.nls.AllNLSTests;
import org.eclipse.pde.ui.tests.preferences.AllPreferenceTests;
import org.eclipse.pde.ui.tests.project.BundleRootTests;
import org.eclipse.pde.ui.tests.project.DynamicPluginProjectReferencesTest;
import org.eclipse.pde.ui.tests.project.PluginRegistryTests;
import org.eclipse.pde.ui.tests.project.ProjectCreationTests;
import org.eclipse.pde.ui.tests.refactoring.PluginManifestChangeTest;
import org.eclipse.pde.ui.tests.runtime.AllPDERuntimeTests;
import org.eclipse.pde.ui.tests.search.SearchablePluginsManagerTest;
import org.eclipse.pde.ui.tests.search.dependencies.GatherUnusedDependenciesOperationExtensionsTest;
import org.eclipse.pde.ui.tests.search.dependencies.GatherUnusedDependenciesOperationTest;
import org.eclipse.pde.ui.tests.target.AllTargetTests;
import org.eclipse.pde.ui.tests.util.PDELabelProviderTest;
import org.eclipse.pde.ui.tests.views.log.AllLogViewTests;
import org.eclipse.pde.ui.tests.wizards.AllNewProjectTests;
import org.eclipse.ui.tests.smartimport.ProjectSmartImportTest;
import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;

@Suite
@SelectClasses({ //
	AllTargetTests.class, //
	AllNewProjectTests.class, //
	AllPreferenceTests.class, //
	AllImportTests.class, //
	AllBundleModelTests.class, //
	AllXMLModelTests.class, //
	AllValidatorTests.class, //
	AllNLSTests.class, //
	AllPDERuntimeTests.class, //
	ExportBundleTests.class, //
	AllLauncherTests.class, //
	AllLogViewTests.class, //
	ProjectCreationTests.class, //
	BundleRootTests.class, //
	PluginRegistryTests.class, //
	ClasspathResolverTest.class, //
	CyclicReexportClasspathTest.class, //
	ChainedReexportClasspathTest.class, //
	ClasspathUpdaterTest.class, //
	PDESchemaHelperTest.class, //
	VMUtilTest.class, //
	ClasspathContributorTest.class, //
	DynamicPluginProjectReferencesTest.class, //
	ClasspathResolutionTest.class, //
	ClasspathResolutionTest2.class, //
		BundleClasspathEntryCacheTest.class, //
	BundleErrorReporterTest.class, //
	AllPDECoreTests.class, //
	ProjectSmartImportTest.class, //
	GatherUnusedDependenciesOperationTest.class, //
	ExtensionInspectorTest.class, //
	ExternalPluginModelBaseTest.class, //
	PluginManifestChangeTest.class, //
	GatherUnusedDependenciesOperationExtensionsTest.class, //
	PDELabelProviderTest.class, //
	ProductInfoSectionTest.class, //
	PreferencesSectionTest.class, //
	SearchablePluginsManagerTest.class, //
})
public class AllPDETests {

}

/*******************************************************************************
 * Copyright (c) 2026 Aleksandar Kurtakov and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Aleksandar Kurtakov - initial API and implementation
 *******************************************************************************/
package org.eclipse.pde.api.tools.util.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.pde.api.tools.internal.APIFileGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The API tools Ant tasks and Maven run {@link APIFileGenerator} without an
 * OSGi framework. Run with plain Maven Surefire to cover that.
 */
@SuppressWarnings("nls")
class APIFileGeneratorHeadlessTest {

	@Test
	void generateApiDescriptionWithoutOsgiFramework(@TempDir Path project) throws Exception {
		Files.createDirectories(project.resolve("META-INF"));
		Files.writeString(project.resolve("META-INF/MANIFEST.MF"), """
				Manifest-Version: 1.0
				Bundle-ManifestVersion: 2
				Bundle-SymbolicName: headless.test
				Bundle-Version: 1.0.0
				Bundle-RequiredExecutionEnvironment: JavaSE-17
				Export-Package: headless.test
				""");
		Path sources = Files.createDirectories(project.resolve("src/headless/test"));
		// sealed types need the Java 17 compliance from the manifest to be parsed
		Files.writeString(sources.resolve("Shape.java"), """
				package headless.test;
				/** @noimplement This interface is not intended to be implemented by clients. */
				public sealed interface Shape permits Circle {}
				""");
		Files.writeString(sources.resolve("Circle.java"), """
				package headless.test;
				/** @noextend This class is not intended to be subclassed by clients. */
				public non-sealed class Circle implements Shape {}
				""");

		APIFileGenerator generator = new APIFileGenerator();
		generator.projectName = "headless.test";
		generator.projectLocation = project.toString();
		generator.binaryLocations = Files.createDirectories(project.resolve("bin")).toString();
		generator.targetFolder = project.resolve("target").toString();
		generator.allowNonApiProject = true;
		generator.generateAPIFile();

		String apiDescription = Files.readString(project.resolve("target/.api_description"));
		assertTrue(apiDescription.contains("<type name=\"Shape\" restrictions=\"1\"/>"), apiDescription);
		assertTrue(apiDescription.contains("<type name=\"Circle\" restrictions=\"2\"/>"), apiDescription);
	}
}

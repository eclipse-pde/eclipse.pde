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
package org.eclipse.pde.core.tests.internal.core.builders;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.pde.internal.core.builders.PDEMarkerFactory;
import org.eclipse.pde.ui.tests.util.ProjectUtils;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;

public class ExtensionsErrorReporterTest {

	private static final String EMPTY = """
			<?xml version="1.0" encoding="UTF-8"?>
			<plugin>
			</plugin>
			""";
	private static final String WITH_EXTENSION_POINT = """
			<?xml version="1.0" encoding="UTF-8"?>
			<plugin>
			   <extension-point id="greeter" name="Greeter"/>
			</plugin>
			""";

	@Rule
	public final TestRule deleteProjects = ProjectUtils.DELETE_CREATED_WORKSPACE_PROJECTS_AFTER;

	@Test
	public void testMarkerIsRemovedWhenExtensionPointIsAdded() throws Exception {
		IFile pluginXml = createProjectAndBuild(EMPTY);
		assertThat(findUselessFileMarkers(pluginXml)).hasSize(1);

		assertThat(changeAndBuildInOneOperation(pluginXml, WITH_EXTENSION_POINT)).isEmpty();
	}

	@Test
	public void testMarkerIsCreatedWhenLastExtensionPointIsRemoved() throws Exception {
		IFile pluginXml = createProjectAndBuild(WITH_EXTENSION_POINT);
		assertThat(findUselessFileMarkers(pluginXml)).isEmpty();

		assertThat(changeAndBuildInOneOperation(pluginXml, EMPTY)).hasSize(1);
	}

	private IFile createProjectAndBuild(String pluginXmlContent) throws CoreException {
		IProject project = ProjectUtils.createPluginProject(getClass().getName(), "1.0.0");
		IFile pluginXml = ProjectUtils.createFile(project, IPath.fromOSString("plugin.xml"), pluginXmlContent);
		project.build(IncrementalProjectBuilder.FULL_BUILD, null);
		return pluginXml;
	}

	/** Builds before resource change listeners are notified about the change. */
	private static List<IMarker> changeAndBuildInOneOperation(IFile file, String content) throws CoreException {
		IWorkspace workspace = file.getWorkspace();
		List<IMarker> markers = new ArrayList<>();
		workspace.run(monitor -> {
			file.setContents(content.getBytes(StandardCharsets.UTF_8), true, false, null);
			file.getProject().build(IncrementalProjectBuilder.INCREMENTAL_BUILD, null);
			markers.addAll(findUselessFileMarkers(file));
		}, workspace.getRoot(), IWorkspace.AVOID_UPDATE, null);
		return markers;
	}

	private static List<IMarker> findUselessFileMarkers(IFile file) throws CoreException {
		return Arrays.stream(file.findMarkers(PDEMarkerFactory.MARKER_ID, false, IResource.DEPTH_ZERO))
				.filter(m -> m.getAttribute(PDEMarkerFactory.PROBLEM_ID, -1) == PDEMarkerFactory.P_USELESS_FILE)
				.toList();
	}
}

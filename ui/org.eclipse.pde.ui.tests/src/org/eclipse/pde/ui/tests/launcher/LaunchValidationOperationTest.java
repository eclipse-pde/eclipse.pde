/*******************************************************************************
 * Copyright (c) 2026 Jinwoo Kwon and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Jinwoo Kwon - initial API and implementation
 *******************************************************************************/
package org.eclipse.pde.ui.tests.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeNotNull;

import java.util.Arrays;
import java.util.Dictionary;
import java.util.List;
import java.util.Set;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.jdt.launching.JavaRuntime;
import org.eclipse.jdt.launching.environments.IExecutionEnvironment;
import org.eclipse.jdt.launching.environments.IExecutionEnvironmentsManager;
import org.eclipse.pde.internal.launching.launcher.LaunchValidationOperation;
import org.junit.Test;
import org.osgi.framework.Constants;

public class LaunchValidationOperationTest {

	/**
	 * Exposes the platform properties computed for a given list of execution
	 * environments matching the launch VM.
	 */
	private static final class Operation extends LaunchValidationOperation {
		private final IExecutionEnvironment[] fEnvironments;

		Operation(IExecutionEnvironment[] environments) {
			super(null, Set.of());
			fEnvironments = environments;
		}

		@Override
		protected IExecutionEnvironment[] getMatchingEnvironments() {
			return fEnvironments;
		}

		Dictionary<String, String> getProperties() throws CoreException {
			return getPlatformProperties()[0];
		}
	}

	@Test
	@SuppressWarnings("deprecation") // the profiles still define FRAMEWORK_EXECUTIONENVIRONMENT
	public void testJava8VMIsValidatedAgainstJavaSE18() throws CoreException {
		IExecutionEnvironmentsManager manager = JavaRuntime.getExecutionEnvironmentsManager();
		assumeNotNull(manager.getEnvironment("JavaSE/compact3-1.8"));
		// the environments a Java 8 VM is compatible with, in the manager's order,
		// which puts the compact profiles after JavaSE-1.8
		List<IExecutionEnvironment> environments = Arrays.asList(manager.getExecutionEnvironments());
		IExecutionEnvironment[] java8 = environments.subList(0,
				environments.indexOf(manager.getEnvironment("JavaSE-9"))).toArray(IExecutionEnvironment[]::new);

		Dictionary<String, String> properties = new Operation(java8).getProperties();

		List<String> executionEnvironments = Arrays
				.asList(properties.get(Constants.FRAMEWORK_EXECUTIONENVIRONMENT).split(",")); //$NON-NLS-1$
		assertEquals("JavaSE-1.8", executionEnvironments.get(executionEnvironments.size() - 1).trim()); //$NON-NLS-1$
	}

}

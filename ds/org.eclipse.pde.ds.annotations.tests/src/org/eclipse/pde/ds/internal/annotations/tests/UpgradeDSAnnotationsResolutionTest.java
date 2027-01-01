package org.eclipse.pde.ds.internal.annotations.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ProjectScope;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.pde.ds.internal.annotations.DSAnnotationMarkerResolutionGenerator;
import org.eclipse.ui.IMarkerResolution;
import org.junit.jupiter.api.Test;

/**
 * Tests the quick fix that upgrades the DS annotation specification version
 * when {@code @Activate} is placed on a constructor where DS<=1.4.
 */
@SuppressWarnings("restriction")
public class UpgradeDSAnnotationsResolutionTest extends CompilationParticipantTest {

	private static final String NO_METHOD_MESSAGE = "Only allowed for methods.";

	private static final String PREFS_NODE = "org.eclipse.pde.ds.annotations";

	private static final String PREF_SPEC_VERSION = "dsVersion";

	private final DSAnnotationMarkerResolutionGenerator generator = new DSAnnotationMarkerResolutionGenerator();

	@Override
	protected String getTestProjectName() {
		return "ds.annotations.test2";
	}

	private IMarker createProblemMarker(String message) throws Exception {
		IMarker marker = testProject.createMarker(DS_PROBLEM_MARKER);
		marker.setAttribute(IMarker.MESSAGE, message);
		return marker;
	}

	@Test
	public void activateOnConstructorReportsErrorWithQuickFix() throws Exception {
		IFile file = testProject.getFile(
				IPath.fromOSString("src/ds/annotations/test2/ActivateConstructorComponent.java"));
		assertTrue(file.exists());
		IMarker[] markers = file.findMarkers(DS_PROBLEM_MARKER, true, IResource.DEPTH_ZERO);
		assertEquals(1, markers.length);
		assertEquals(NO_METHOD_MESSAGE, markers[0].getAttribute(IMarker.MESSAGE));

		assertTrue(generator.hasResolutions(markers[0]));
		IMarkerResolution[] resolutions = generator.getResolutions(markers[0]);
		assertEquals(1, resolutions.length);
		assertEquals("Upgrade DS annotation for '" + testProject.getName() + "'", resolutions[0].getLabel());
	}

	@Test
	public void noQuickFixForUnrelatedMessage() throws Exception {
		IMarker marker = createProblemMarker("Duplicate configuration PID.");
		try {
			assertFalse(generator.hasResolutions(marker));
			assertEquals(0, generator.getResolutions(marker).length);
		} finally {
			marker.delete();
		}
	}

	@Test
	public void noQuickFixForOtherMarkerType() throws Exception {
		IMarker marker = testProject.createMarker(IMarker.PROBLEM);
		marker.setAttribute(IMarker.MESSAGE, NO_METHOD_MESSAGE);
		try {
			assertFalse(generator.hasResolutions(marker));
		} finally {
			marker.delete();
		}
	}

	@Test
	public void quickFixOfferedForSpecVersion1_3() throws Exception {
		IMarker marker = createProblemMarker(NO_METHOD_MESSAGE);
		try {
			assertTrue(generator.hasResolutions(marker));
			assertEquals(1, generator.getResolutions(marker).length);
		} finally {
			marker.delete();
		}
	}

	@Test
	public void noQuickFixWhenSpecVersionIs1_4OrHigher() throws Exception {
		IEclipsePreferences prefs = new ProjectScope(testProject).getNode(PREFS_NODE);
		String oldValue = prefs.get(PREF_SPEC_VERSION, null);
		IMarker marker = createProblemMarker(NO_METHOD_MESSAGE);
		try {
			prefs.put(PREF_SPEC_VERSION, "V1_4");
			prefs.flush();
			assertFalse(generator.hasResolutions(marker));
			assertEquals(0, generator.getResolutions(marker).length);
		} finally {
			marker.delete();
			if (oldValue == null) {
				prefs.remove(PREF_SPEC_VERSION);
			} else {
				prefs.put(PREF_SPEC_VERSION, oldValue);
			}
			prefs.flush();
			Job.getJobManager().join(ResourcesPlugin.FAMILY_AUTO_BUILD, null);
		}
	}
}

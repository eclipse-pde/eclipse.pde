/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.pde.ui.tests.views.imagebrowser;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.eclipse.core.runtime.IPath;
import org.eclipse.pde.internal.ui.views.imagebrowser.ImageElement;
import org.eclipse.pde.internal.ui.views.imagebrowser.SaveToWorkspace;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.junit.jupiter.api.Test;

public class SaveToWorkspaceTest {

	private static final byte[] SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
	private static final byte[] PNG_MAGIC = { (byte) 0x89, 'P', 'N', 'G' };

	private static ImageElement element(String path) {
		return new ImageElement(() -> new ImageData(1, 1, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF)), () -> SVG,
				"plugin", path);
	}

	@Test
	public void svgIsSavedUnchangedAsSvg() throws Exception {
		assertArrayEquals(SVG, SaveToWorkspace.encode(element("icons/a.svg"), IPath.fromOSString("p/b.svg")));
	}

	@Test
	public void svgIsRasterizedWhenSavedAsPng() throws Exception {
		byte[] bytes = SaveToWorkspace.encode(element("icons/a.svg"), IPath.fromOSString("p/b.png"));
		assertEquals(Arrays.toString(PNG_MAGIC), Arrays.toString(Arrays.copyOf(bytes, 4)));
	}

	@Test
	public void rasterImageIsNeverWrittenAsSvg() throws Exception {
		byte[] bytes = SaveToWorkspace.encode(element("icons/a.png"), IPath.fromOSString("p/b.svg"));
		assertEquals(Arrays.toString(PNG_MAGIC), Arrays.toString(Arrays.copyOf(bytes, 4)));
	}
}

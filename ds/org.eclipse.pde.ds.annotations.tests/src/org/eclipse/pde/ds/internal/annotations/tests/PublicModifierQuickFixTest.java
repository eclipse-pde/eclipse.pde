/*******************************************************************************
 * Copyright (c) 2026 IBM Corporation and others.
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
package org.eclipse.pde.ds.internal.annotations.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;

import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jface.text.Document;
import org.eclipse.pde.ds.internal.annotations.PublicModifierMarkerResolutionGenerator;
import org.eclipse.text.edits.TextEdit;
import org.junit.jupiter.api.Test;

/**
 * Tests the text edit computed by the "Make constructor public" quick fix.
 */
@SuppressWarnings("restriction")
public class PublicModifierQuickFixTest {

	private static final String ACTIVATE = "@Activate";

	private static Map<String, String> options() {
		Map<String, String> options = JavaCore.getOptions();
		JavaCore.setComplianceOptions(JavaCore.VERSION_21, options);
		return options;
	}

	/**
	 * Applies the quick fix for the constructor whose <code>@Activate</code>
	 * annotation is the first one in the source and returns the resulting source, or
	 * <code>null</code> if the quick fix computed no edit.
	 */
	private static String fix(String source) throws Exception {
		TextEdit edit = PublicModifierMarkerResolutionGenerator.addPublicModifier(source, source.indexOf(ACTIVATE),
				options());
		if (edit == null) {
			return null;
		}
		Document document = new Document(source);
		edit.apply(document);
		return document.get();
	}

	/** Collapses whitespace so assertions do not depend on the line layout. */
	private static String normalized(String source) {
		return source.replaceAll("\\s+", " ").trim();
	}

	@Test
	public void packagePrivateConstructorGetsPublicModifier() throws Exception {
		String result = fix("class A {\n\t@Activate\n\tA(B b) {}\n}");
		assertNotNull(result);
		assertEquals("class A { @Activate public A(B b) {} }", normalized(result));
	}

	@Test
	public void packagePrivateConstructorWithSeveralAnnotations() throws Exception {
		String result = fix("class A {\n\t@Deprecated @Activate\n\tA(B b) {}\n}");
		assertNotNull(result);
		assertEquals("class A { @Deprecated @Activate public A(B b) {} }", normalized(result));
	}

	@Test
	public void privateModifierIsReplaced() throws Exception {
		assertEquals("class A {\n\t@Activate\n\tpublic A(B b) {}\n}",
				fix("class A {\n\t@Activate\n\tprivate A(B b) {}\n}"));
	}

	@Test
	public void protectedModifierIsReplaced() throws Exception {
		assertEquals("class A {\n\t@Activate public A(B b) {}\n}",
				fix("class A {\n\t@Activate protected A(B b) {}\n}"));
	}

	@Test
	public void accessModifierBeforeAnnotationIsReplaced() throws Exception {
		assertEquals("class A {\n\tpublic @Activate A(B b) {}\n}", fix("class A {\n\tprivate @Activate A(B b) {}\n}"));
	}

	@Test
	public void alreadyPublicConstructorIsNotChanged() throws Exception {
		assertNull(fix("class A {\n\t@Activate\n\tpublic A(B b) {}\n}"));
	}

	@Test
	public void methodIsNotChanged() throws Exception {
		assertNull(fix("class A {\n\t@Activate\n\tvoid activate() {}\n}"));
	}

	@Test
	public void onlyConstructorAtOffsetIsChanged() throws Exception {
		String result = fix("class A {\n\t@Activate\n\tA(B b) {}\n\tclass In { @Activate In() {} }\n}");
		assertNotNull(result);
		assertEquals("class A { @Activate public A(B b) {} class In { @Activate In() {} } }", normalized(result));
	}
}

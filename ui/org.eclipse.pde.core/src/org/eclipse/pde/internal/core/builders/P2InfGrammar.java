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
package org.eclipse.pde.internal.core.builders;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The key grammar of a p2.inf (p2 advice) file as understood by p2's
 * <code>AdviceFileParser</code>. The grammar is a tree of key segments. A
 * segment is either a fixed name or a numeric index (<code>requires.0</code>).
 */
public final class P2InfGrammar {

	/** Result of {@link P2InfGrammar#check(String)}. */
	public record KeyProblem(Kind kind, String key) {
		public enum Kind {
			UNKNOWN_KEY,
			/** A numeric index is missing, e.g. <code>requires.namespace</code> */
			MISSING_INDEX
		}
	}

	/**
	 * A group (e.g. <code>units.0</code>) that lacks required attributes.
	 * <code>firstKey</code> is the first key of the group and locates the problem.
	 */
	public record RequiredProblem(String group, List<String> missing, String firstKey) {
	}

	private record Group(String kind, String firstKey, Set<String> defined) {
	}

	public static final class Node {
		private final String name;
		private final boolean index;
		private final boolean terminal;
		private final List<Node> children = new ArrayList<>();

		private Node(String name, boolean index, boolean terminal) {
			this.name = name;
			this.index = index;
			this.terminal = terminal;
		}

		Node add(Node child) {
			children.add(child);
			return this;
		}

		Node leaf(String... names) {
			for (String n : names) {
				children.add(new Node(n, false, true));
			}
			return this;
		}

		public List<Node> getChildren() {
			return children;
		}

		public boolean isIndex() {
			return index;
		}

		/** @return <code>true</code> if a key may end with this segment */
		public boolean isTerminal() {
			return terminal;
		}

		public String getName() {
			return name;
		}

		private Node indexChild() {
			for (Node child : children) {
				if (child.index) {
					return child;
				}
			}
			return null;
		}

		/**
		 * @return the child addressed by the key segment or <code>null</code>
		 *         if the segment is not valid here
		 */
		public Node next(String segment) {
			Node indexChild = indexChild();
			if (indexChild != null) {
				return isNumeric(segment) ? indexChild : null;
			}
			for (Node child : children) {
				if (child.name.equals(segment)) {
					return child;
				}
			}
			return null;
		}
	}

	/** Required attributes by group kind */
	private static final Map<String, List<String>> UNIT_ATTRIBUTES = Map.of("units", List.of("id"), "iu", List.of("id")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$

	private static final Map<String, List<String>> CAPABILITY_ATTRIBUTES = Map.of( //
			"provides", List.of("namespace", "name"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
			"requires", List.of("namespace", "name"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
			"metaRequirements", List.of("namespace", "name")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

	/** p2 ignores namespace and name in these groups if matchExp is defined */
	private static final Set<String> MATCH_EXP_GROUPS = Set.of("requires", "metaRequirements"); //$NON-NLS-1$ //$NON-NLS-2$

	private static final Node ROOT = buildGrammar();

	private P2InfGrammar() {
	}

	public static Node getRoot() {
		return ROOT;
	}

	private static Node named(String name) {
		return new Node(name, false, false);
	}

	private static Node index() {
		return new Node("{#}", true, false); //$NON-NLS-1$
	}

	private static Node indexed(String name, String... attributes) {
		Node index = index();
		index.leaf(attributes);
		return named(name).add(index);
	}

	private static Node instructions() {
		Node instructions = named("instructions"); //$NON-NLS-1$
		for (String phase : List.of("install", "configure", "unconfigure", "uninstall")) { //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
			instructions.add(new Node(phase, false, true).leaf("import")); //$NON-NLS-1$
		}
		return instructions;
	}

	private static Node buildGrammar() {
		Node root = named("root"); //$NON-NLS-1$
		addCommonKeys(root, named("update").leaf("id", "range", "severity", "description")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
		root.add(unit("units")); //$NON-NLS-1$
		root.add(unit("iu")); //$NON-NLS-1$
		return root;
	}

	/**
	 * Adds the keys that are valid at the top level of the file as well as
	 * inside a unit (<code>units.N</code> / <code>iu.N</code>).
	 */
	private static void addCommonKeys(Node parent, Node update) {
		parent.add(indexed("provides", "namespace", "name", "version")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
		parent.add(indexed("requires", "namespace", "name", "range", "matchExp", "greedy", "optional", "multiple", "filter", //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$ //$NON-NLS-7$ //$NON-NLS-8$ //$NON-NLS-9$
				"min", "max")); //$NON-NLS-1$ //$NON-NLS-2$
		parent.add(indexed("metaRequirements", "namespace", "name", "range", "matchExp", "greedy", "optional", "multiple")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$ //$NON-NLS-7$ //$NON-NLS-8$
		parent.add(indexed("properties", "name", "value")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		parent.add(update);
		parent.add(instructions());
	}

	private static Node unit(String name) {
		Node unit = named(name);
		Node index = index();
		unit.add(index);
		index.leaf("id", "version", "singleton", "filter"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
		index.add(named("copyright").leaf("location")); //$NON-NLS-1$ //$NON-NLS-2$
		index.add(named("touchpoint").leaf("id", "version")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		index.add(indexed("artifacts", "id", "version", "classifier")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
		index.add(indexed("licenses", "location")); //$NON-NLS-1$ //$NON-NLS-2$
		index.add(indexed("hostRequirements", "namespace", "name", "range", "greedy", "optional", "multiple")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$ //$NON-NLS-7$
		addCommonKeys(index, named("update").leaf("match", "id", "range", "severity", "description")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
		return unit;
	}

	/**
	 * Checks the spelling of the key and that numeric indices are present.
	 * Incomplete keys (e.g. <code>requires.0</code>) are fine.
	 *
	 * @return the first problem found or <code>null</code>
	 */
	public static KeyProblem check(String key) {
		Node node = ROOT;
		for (String segment : key.split("\\.", -1)) { //$NON-NLS-1$
			Node next = node.next(segment);
			if (next == null) {
				KeyProblem.Kind kind = node.indexChild() != null ? KeyProblem.Kind.MISSING_INDEX : KeyProblem.Kind.UNKNOWN_KEY;
				return new KeyProblem(kind, key);
			}
			node = next;
		}
		return null;
	}

	/**
	 * Checks that every <code>units.N</code> and <code>iu.N</code> defines an
	 * <code>id</code>. Expects keys that passed {@link #check(String)}.
	 */
	public static List<RequiredProblem> checkUnitIds(Collection<String> keys) {
		return checkRequired(keys, UNIT_ATTRIBUTES);
	}

	/**
	 * Checks that every <code>provides.N</code>, <code>requires.N</code> and
	 * <code>metaRequirements.N</code> (also inside units) defines
	 * <code>namespace</code> and <code>name</code>, unless it defines
	 * <code>matchExp</code>. Expects keys that passed {@link #check(String)}.
	 */
	public static List<RequiredProblem> checkNamespaceAndName(Collection<String> keys) {
		return checkRequired(keys, CAPABILITY_ATTRIBUTES);
	}

	private static List<RequiredProblem> checkRequired(Collection<String> keys, Map<String, List<String>> required) {
		Map<String, Group> groups = new LinkedHashMap<>();
		for (String key : keys) {
			String[] segments = key.split("\\.", -1); //$NON-NLS-1$
			for (int i = 1; i < segments.length; i++) {
				if (!isNumeric(segments[i]) || !required.containsKey(segments[i - 1])) {
					continue;
				}
				String kind = segments[i - 1];
				String name = String.join(".", Arrays.copyOfRange(segments, 0, i + 1)); //$NON-NLS-1$
				Group group = groups.computeIfAbsent(name, n -> new Group(kind, key, new HashSet<>()));
				// only a key ending right after the attribute defines it
				if (i + 2 == segments.length) {
					group.defined().add(segments[i + 1]);
				}
			}
		}
		List<RequiredProblem> problems = new ArrayList<>();
		groups.forEach((name, group) -> {
			if (MATCH_EXP_GROUPS.contains(group.kind()) && group.defined().contains("matchExp")) { //$NON-NLS-1$
				return;
			}
			List<String> missing = required.get(group.kind()).stream().filter(a -> !group.defined().contains(a)).toList();
			if (!missing.isEmpty()) {
				problems.add(new RequiredProblem(name, missing, group.firstKey()));
			}
		});
		return problems;
	}

	private static boolean isNumeric(String segment) {
		return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
	}
}

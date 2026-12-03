/*******************************************************************************
 *  Copyright (c) 2026 Vector Informatik GmbH and others.
 *
 *  This program and the accompanying materials
 *  are made available under the terms of the Eclipse Public License 2.0
 *  which accompanies this distribution, and is available at
 *  https://www.eclipse.org/legal/epl-2.0/
 *
 *  SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.pde.core.tests.internal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IRegistryChangeEvent;
import org.eclipse.core.runtime.IRegistryChangeListener;
import org.eclipse.pde.core.plugin.IPluginModelBase;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.PDEExtensionRegistry;
import org.eclipse.pde.ui.tests.util.ProjectUtils;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;

/**
 * Registry change listeners can be added to and removed from the PDE extension
 * registry while it has no underlying registry, because it was not created yet
 * or was discarded by a target reload. A listener added meanwhile receives the
 * events of the registry created later, a listener removed meanwhile does not.
 */
public class PDEExtensionRegistryListenerTest {

	private static final long EVENT_TIMEOUT_SECONDS = 30;

	@Rule
	public final TestRule clearWorkspace = ProjectUtils.DELETE_ALL_WORKSPACE_PROJECTS_BEFORE_AND_AFTER;

	private final PDEExtensionRegistry registry = PDECore.getDefault().getExtensionsRegistry();
	private final List<IRegistryChangeListener> addedListeners = new ArrayList<>();

	@After
	public void removeListeners() {
		addedListeners.forEach(registry::removeListener);
	}

	@Test
	public void testListenerAddedAfterTargetReloadReceivesEvents() throws Exception {
		String namespace = "registry.listener.added";
		registry.targetReloaded();
		RecordingListener listener = addListener(namespace);
		createRegistry();

		contributeExtension(namespace);

		assertTrue("listener received no registry change event", listener.awaitDeltas(EVENT_TIMEOUT_SECONDS));
	}

	@Test
	public void testListenerRemovedAfterTargetReloadReceivesNoEvents() throws Exception {
		String namespace = "registry.listener.removed";
		createRegistry();
		RecordingListener listener = addListener(namespace);
		registry.targetReloaded();
		registry.removeListener(listener);
		// attached after the removed listener would be, so it is notified later
		RecordingListener sentinel = addListener(namespace);
		createRegistry();

		contributeExtension(namespace);

		assertTrue("sentinel received no registry change event", sentinel.awaitDeltas(EVENT_TIMEOUT_SECONDS));
		assertFalse("removed listener received a registry change event", listener.hasDeltas());
	}

	@Test
	public void testListenerRemovedWhileRegistryAttachesListenersReceivesNoEvents() throws Exception {
		String namespace = "registry.listener.removedDuringAttachment";
		RecordingListener removed = addListener(namespace);
		RecordingListener remaining = addListener(namespace);

		createRegistryPausedAfterAttaching(removed, () -> registry.removeListener(removed));
		// attached after the removed listener would be, so it is notified later
		RecordingListener sentinel = addListener(namespace);

		contributeExtension(namespace);

		assertTrue("sentinel received no registry change event", sentinel.awaitDeltas(EVENT_TIMEOUT_SECONDS));
		assertFalse("removed listener received a registry change event", removed.hasDeltas());
		assertTrue("remaining listener received no registry change event", remaining.hasDeltas());
	}

	@Test
	public void testListenerAddedWhileRegistryAttachesListenersLeavesNoListenerDetached() throws Exception {
		String namespace = "registry.listener.addedDuringAttachment";
		RecordingListener first = addListener(namespace);
		RecordingListener second = addListener(namespace);
		RecordingListener added = new RecordingListener(namespace);
		addedListeners.add(added);

		createRegistryPausedAfterAttaching(first, () -> registry.addListener(added));

		contributeExtension(namespace);

		assertTrue("second listener received no registry change event", second.awaitDeltas(EVENT_TIMEOUT_SECONDS));
		assertTrue("added listener received no registry change event", added.awaitDeltas(EVENT_TIMEOUT_SECONDS));
	}

	@Test
	public void testAddListenerDoesNotCreateRegistry() {
		PDEExtensionRegistry uncreatedRegistry = new PDEExtensionRegistry(new IPluginModelBase[0]) {
			@Override
			protected IExtensionRegistry getRegistry() {
				throw new AssertionError("registry must not be created");
			}
		};
		IRegistryChangeListener listener = event -> {
		};
		try {
			uncreatedRegistry.addListener(listener);
			uncreatedRegistry.removeListener(listener);
		} finally {
			uncreatedRegistry.dispose();
		}
	}

	private RecordingListener addListener(String namespace) {
		RecordingListener listener = new RecordingListener(namespace);
		addedListeners.add(listener);
		registry.addListener(listener);
		return listener;
	}

	private void createRegistry() {
		registry.findExtensions("org.eclipse.pde.core.source", false);
	}

	/**
	 * Discards the registry, creates it again in another thread and runs the
	 * given listener change while that thread pauses in attaching the remembered
	 * listeners, right after it took the given one. The creation resumes once the
	 * change has returned or waits for the creation.
	 */
	private void createRegistryPausedAfterAttaching(IRegistryChangeListener pauseAfter, Runnable listenerChange)
			throws Exception {
		Field field = PDEExtensionRegistry.class.getDeclaredField("fListeners");
		field.setAccessible(true);
		@SuppressWarnings("unchecked")
		ArrayList<IRegistryChangeListener> originalListeners = (ArrayList<IRegistryChangeListener>) field.get(registry);
		PausingListenerList pausingListeners = new PausingListenerList(originalListeners, pauseAfter);
		// swapped and discarded under the monitor that creation holds, so that no
		// registry created by any thread before this attaches from the pausing list
		synchronized (registry) {
			field.set(registry, pausingListeners);
			registry.targetReloaded();
		}
		AtomicReference<Throwable> creationFailure = new AtomicReference<>();
		AtomicReference<Throwable> changeFailure = new AtomicReference<>();
		Thread creator = newThread("registry creator", this::createRegistry, creationFailure);
		Thread changer = newThread("listener changer", listenerChange, changeFailure);
		try {
			creator.start();
			assertTrue("registry creation did not attach the listeners",
					pausingListeners.paused.await(EVENT_TIMEOUT_SECONDS, TimeUnit.SECONDS));
			changer.start();
			awaitBlockedOrTerminated(changer);
		} finally {
			pausingListeners.resume.countDown();
			creator.join(TimeUnit.SECONDS.toMillis(EVENT_TIMEOUT_SECONDS));
			changer.join(TimeUnit.SECONDS.toMillis(EVENT_TIMEOUT_SECONDS));
			// the fixed registry locks the list itself, so swap it back under that lock
			synchronized (pausingListeners) {
				originalListeners.clear();
				originalListeners.addAll(pausingListeners);
				field.set(registry, originalListeners);
			}
		}
		assertFalse("registry creation did not finish", creator.isAlive());
		assertFalse("listener change did not finish", changer.isAlive());
		assertNull("registry creation failed", creationFailure.get());
		assertNull("listener change failed", changeFailure.get());
	}

	private static Thread newThread(String name, Runnable action, AtomicReference<Throwable> failure) {
		Thread thread = new Thread(() -> {
			try {
				action.run();
			} catch (Throwable e) {
				failure.set(e);
			}
		}, name);
		thread.setDaemon(true);
		return thread;
	}

	private static void awaitBlockedOrTerminated(Thread thread) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(EVENT_TIMEOUT_SECONDS);
		while (thread.getState() != Thread.State.BLOCKED && thread.getState() != Thread.State.TERMINATED) {
			assertTrue("listener change neither returned nor waits for a lock", System.nanoTime() < deadline);
			Thread.sleep(1);
		}
	}

	/**
	 * Creates a plug-in project declaring an extension point and an extension to
	 * it, which the PDE extension registry adds as a contribution in the
	 * namespace of the given symbolic name.
	 */
	private static void contributeExtension(String symbolicName) throws CoreException {
		IProject project = ProjectUtils.createPluginProject(symbolicName, symbolicName, "1.0.0",
				(description, service) -> description.setSingleton(true));
		ProjectUtils.createFile(project, IPath.fromOSString("plugin.xml"), """
				<?xml version="1.0" encoding="UTF-8"?>
				<?eclipse version="3.4"?>
				<plugin>
				   <extension-point id="point" name="point"/>
				   <extension point="%s.point">
				      <element/>
				   </extension>
				</plugin>
				""".formatted(symbolicName));
	}

	/**
	 * Lets the registry's attachment of its remembered listeners pause right
	 * after the iteration took the given listener, as no listener code runs there.
	 */
	@SuppressWarnings("serial")
	private static final class PausingListenerList extends ArrayList<IRegistryChangeListener> {

		private final IRegistryChangeListener pauseAfter;
		final CountDownLatch paused = new CountDownLatch(1);
		final CountDownLatch resume = new CountDownLatch(1);

		PausingListenerList(List<IRegistryChangeListener> listeners, IRegistryChangeListener pauseAfter) {
			super(listeners);
			this.pauseAfter = pauseAfter;
		}

		@Override
		public Iterator<IRegistryChangeListener> iterator() {
			Iterator<IRegistryChangeListener> iterator = super.iterator();
			return new Iterator<>() {
				@Override
				public boolean hasNext() {
					return iterator.hasNext();
				}

				@Override
				public IRegistryChangeListener next() {
					IRegistryChangeListener next = iterator.next();
					if (next == pauseAfter && paused.getCount() > 0) {
						paused.countDown();
						try {
							resume.await(EVENT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
					}
					return next;
				}
			};
		}
	}

	private static final class RecordingListener implements IRegistryChangeListener {

		private final String namespace;
		private boolean receivedDeltas;

		RecordingListener(String namespace) {
			this.namespace = namespace;
		}

		@Override
		public synchronized void registryChanged(IRegistryChangeEvent event) {
			// the event and its deltas are valid only during this call
			if (event.getExtensionDeltas(namespace).length > 0) {
				receivedDeltas = true;
				notifyAll();
			}
		}

		synchronized boolean hasDeltas() {
			return receivedDeltas;
		}

		synchronized boolean awaitDeltas(long timeoutSeconds) throws InterruptedException {
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
			while (!receivedDeltas) {
				long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
				if (remainingMillis <= 0) {
					return false;
				}
				wait(remainingMillis);
			}
			return true;
		}
	}
}

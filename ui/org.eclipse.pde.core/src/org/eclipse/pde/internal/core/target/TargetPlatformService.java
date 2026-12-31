/*******************************************************************************
 * Copyright (c) 2008, 2024 IBM Corporation and others.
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
 *     Alexander Fedorov <alexander.fedorov@arsysop.ru> - Bug 541067
 *******************************************************************************/
package org.eclipse.pde.internal.core.target;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.MultiStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.URIUtil;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.e4.core.contexts.EclipseContextFactory;
import org.eclipse.e4.core.contexts.IEclipseContext;
import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.equinox.frameworkadmin.BundleInfo;
import org.eclipse.equinox.p2.metadata.IInstallableUnit;
import org.eclipse.osgi.service.datalocation.Location;
import org.eclipse.osgi.util.NLS;
import org.eclipse.pde.core.plugin.IPluginModelBase;
import org.eclipse.pde.core.target.ITargetDefinition;
import org.eclipse.pde.core.target.ITargetHandle;
import org.eclipse.pde.core.target.ITargetLocation;
import org.eclipse.pde.core.target.ITargetPlatformService;
import org.eclipse.pde.core.target.LoadTargetDefinitionJob;
import org.eclipse.pde.core.target.NameVersionDescriptor;
import org.eclipse.pde.core.target.TargetBundle;
import org.eclipse.pde.core.target.TargetEvents;
import org.eclipse.pde.internal.core.ICoreConstants;
import org.eclipse.pde.internal.core.PDECore;
import org.eclipse.pde.internal.core.PDEPreferencesManager;
import org.eclipse.pde.internal.core.TargetDefinitionManager;
import org.eclipse.pde.internal.core.TargetPlatformHelper;
import org.eclipse.pde.internal.core.target.IUBundleContainer.UnitDeclaration;
import org.osgi.service.prefs.BackingStoreException;

/**
 * Target platform service implementation.
 *
 * @since 3.5
 */
public class TargetPlatformService implements ITargetPlatformService {

	/**
	 * Sent asynchronously after a target definition was loaded as the target
	 * platform, also when it already was the workspace target. Unlike on
	 * {@link TargetEvents#TOPIC_WORKSPACE_TARGET_CHANGED}, the plug-in models of the
	 * target are available by then. The {@link IEventBroker#DATA data} is the loaded
	 * {@link ITargetDefinition}.
	 */
	public static final String TOPIC_WORKSPACE_TARGET_LOADED = "org/eclipse/pde/internal/core/target/workspaceTargetLoaded"; //$NON-NLS-1$

	/**
	 * Service instance
	 */
	private static ITargetPlatformService fgDefault;

	/**
	 * External File Targets
	 */
	private static Map<URI, ExternalFileTargetHandle> fExtTargetHandles;

	/**
	 * The target definition currently being used as the target platform for
	 * the workspace.
	 */
	private final AtomicReference<ITargetDefinition> fWorkspaceTarget = new AtomicReference<>();

	/**
	 * vm arguments for default target
	 */
	private StringBuilder fVMArguments;

	/** Path of the active target's backing workspace file, or {@code null}; watched for changes. */
	private volatile IPath fActiveTargetFilePath;

	private IResourceChangeListener fActiveTargetFileListener;

	/** Delay used to coalesce reloads triggered by changes to the active target's file. */
	private static final long RELOAD_COALESCE_DELAY_MS = 500;

	/** The reload job scheduled last, kept so a follow-up change can cancel it. */
	private final AtomicReference<Job> fRunningReload = new AtomicReference<>();

	/**
	 * Debounced reload job: rescheduling on each change coalesces a burst of file
	 * events into a single {@link LoadTargetDefinitionJob}.
	 */
	private final Job fReloadJob = Job.create(Messages.TargetPlatformService_8, monitor -> {
		ITargetHandle handle = getWorkspaceTargetHandle();
		if (handle != null && handle.exists()) {
			reload(handle.getTargetDefinition());
		}
	});

	private TargetPlatformService() {
	}

	/**
	 * The target service should be obtained by requesting the {@link ITargetPlatformService} from OSGi. This
	 * method should only be used internally be PDE.
	 *
	 * @return The singleton implementation of this service
	 */
	public synchronized static ITargetPlatformService getDefault() {
		if (fgDefault == null) {
			fgDefault = new TargetPlatformService();
		}
		return fgDefault;
	}

	@Override
	public void deleteTarget(ITargetHandle handle) throws CoreException {
		if (handle instanceof ExternalFileTargetHandle) {
			fExtTargetHandles.remove(((ExternalFileTargetHandle) handle).getLocation());
		}
		((AbstractTargetHandle) handle).delete();
		TargetPlatformHelper.getTargetDefinitionMap().remove(handle);
		scheduleEvent(TargetEvents.TOPIC_TARGET_DELETED, handle);
	}

	@Override
	public ITargetHandle getTarget(IFile file) {
		return new WorkspaceFileTargetHandle(file);
	}

	@Override
	public ITargetHandle getTarget(String memento) throws CoreException {
		try {
			URI uri = new URI(memento);
			String scheme = uri.getScheme();
			if (scheme != null) {
				switch (scheme) {
				case WorkspaceFileTargetHandle.SCHEME:
					return WorkspaceFileTargetHandle.restoreHandle(uri);
				case LocalTargetHandle.SCHEME:
					return LocalTargetHandle.restoreHandle(uri);
				case ExternalFileTargetHandle.SCHEME:
					return ExternalFileTargetHandle.restoreHandle(uri);
				case RemoteTargetHandle.SCHEME:
					return RemoteTargetHandle.get(memento.substring(RemoteTargetHandle.SCHEME.length() + 1));
				default:
					break;
				}
			}
		} catch (URISyntaxException e) {
			throw new CoreException(Status.error(Messages.TargetPlatformService_0, e));
		}
		throw new CoreException(
				Status.error(NLS.bind(Messages.TargetPlatformService_1, memento,
						Stream.of(WorkspaceFileTargetHandle.SCHEME, LocalTargetHandle.SCHEME,
								ExternalFileTargetHandle.SCHEME, RemoteTargetHandle.SCHEME)
								.collect(Collectors.joining(", "))), //$NON-NLS-1$
						null));
	}

	@Override
	public ITargetHandle getTarget(URI uri) {
		if (fExtTargetHandles == null) {
			fExtTargetHandles = new LinkedHashMap<>(10);
		}
		if (fExtTargetHandles.containsKey(uri)) {
			return fExtTargetHandles.get(uri);
		}
		ExternalFileTargetHandle externalTarget = new ExternalFileTargetHandle(uri);
		fExtTargetHandles.put(uri, externalTarget);
		return externalTarget;
	}

	@Override
	public ITargetHandle[] getTargets(IProgressMonitor monitor) {
		List<ITargetHandle> local = findLocalTargetDefinitions();
		List<WorkspaceFileTargetHandle> ws = findWorkspaceTargetDefinitions();
		local.addAll(ws);
		if (fExtTargetHandles != null) {
			// If an external target is inaccessible then don't show it. But keep the reference in case it becomes accessible later
			Collection<ExternalFileTargetHandle> externalTargets = fExtTargetHandles.values();
			for (ExternalFileTargetHandle target : externalTargets) {
				if (target.exists()) {
					local.add(target);
				}
			}
		} else {
			PDEPreferencesManager preferences = PDECore.getDefault().getPreferencesManager();
			String memento = preferences.getString(ICoreConstants.WORKSPACE_TARGET_HANDLE);
			if (memento != null && memento.length() != 0 && !memento.equals(ICoreConstants.NO_TARGET)) {
				try {
					URI uri = new URI(memento);
					String scheme = uri.getScheme();
					if (ExternalFileTargetHandle.SCHEME.equals(scheme)) {
						ITargetHandle target = getTarget(uri);
						local.add(target);
					}
				} catch (URISyntaxException e) {
					// ignore
				}
			}
		}
		return local.toArray(new ITargetHandle[local.size()]);
	}

	/**
	 * Finds and returns all local target definition handles
	 *
	 * @return all local target definition handles
	 */
	private List<ITargetHandle> findLocalTargetDefinitions() {
		IPath containerPath = LocalTargetHandle.LOCAL_TARGET_CONTAINER_PATH;
		List<ITargetHandle> handles = new ArrayList<>(10);
		final File directory = containerPath.toFile();
		if (directory.isDirectory()) {
			FilenameFilter filter = (dir, name) -> dir.equals(directory) && name.endsWith(ICoreConstants.TARGET_FILE_EXTENSION);
			File[] files = directory.listFiles(filter);
			for (File file : files) {
				try {
					handles.add(LocalTargetHandle.restoreHandle(file.toURI()));
				} catch (CoreException e) {
					PDECore.log(e);
				}
			}
		}
		return handles;
	}

	/**
	 * Finds and returns all target definition handles defined by workspace files
	 *
	 * @return all target definition handles in the workspace
	 */
	private List<WorkspaceFileTargetHandle> findWorkspaceTargetDefinitions() {
		List<IFile> files = new ArrayList<>(10);
		try {
			ResourcesPlugin.getWorkspace().getRoot().accept(proxy -> {
				if (proxy.getType() == IResource.FILE) {
					if (ICoreConstants.TARGET_FILE_EXTENSION
							.equalsIgnoreCase(IPath.fromOSString(proxy.getName()).getFileExtension())) {
						files.add((IFile) proxy.requestResource());
					}
					return false;
				}
				return true;
			}, IResource.NONE);
		} catch (CoreException e) {
			PDECore.log(e);
			return List.of();
		}
		return files.stream().map(WorkspaceFileTargetHandle::new).toList();
	}

	@Override
	public ITargetLocation newDirectoryLocation(String path) {
		return new DirectoryBundleContainer(path);
	}

	@Override
	public ITargetLocation newProfileLocation(String home, String configurationLocation) {
		return new ProfileBundleContainer(home, configurationLocation);
	}

	@Override
	public ITargetDefinition newTarget() {
		return new TargetDefinition(new LocalTargetHandle());
	}

	@Override
	public void saveTargetDefinition(ITargetDefinition definition) throws CoreException {
		((AbstractTargetHandle) definition.getHandle()).save(definition);
	}

	@Override
	public ITargetLocation newFeatureLocation(String home, String id, String version) {
		return new FeatureBundleContainer(home, id, version);
	}

	@Override
	public ITargetHandle getWorkspaceTargetHandle() throws CoreException {
		PDEPreferencesManager preferences = PDECore.getDefault().getPreferencesManager();
		String memento = preferences.getString(ICoreConstants.WORKSPACE_TARGET_HANDLE);
		if (memento != null && memento.length() != 0 && !memento.equals(ICoreConstants.NO_TARGET)) {
			return getTarget(memento);
		}
		return null;
	}

	@Override
	public synchronized ITargetDefinition getWorkspaceTargetDefinition() throws CoreException {
		ITargetDefinition workspaceTarget = fWorkspaceTarget.get();
		if (workspaceTarget != null && workspaceTarget.getHandle().equals(getWorkspaceTargetHandle())) {
			return workspaceTarget;
		}

		// If no target definition has been chosen before, try using preferences
		initDefaultTargetPlatformDefinition();

		// Load and resolve
		String memento = PDECore.getDefault().getPreferencesManager().getString(ICoreConstants.WORKSPACE_TARGET_HANDLE);
		ITargetDefinition target = null;
		if (memento == null || memento.equals("") || memento.equals(ICoreConstants.NO_TARGET)) { //$NON-NLS-1$
			target = newTarget();
		} else {
			ITargetHandle handle = getTarget(memento);
			target = handle.getTargetDefinition();
		}

		setWorkspaceTargetDefinition(target, true);
		return target;
	}

	/**
	 * Updates the current stored target. Provided to pass along a possibly resolved
	 * target rather than force it to be resolved again. This method will not update
	 * the stored {@link ICoreConstants#WORKSPACE_TARGET_HANDLE}, use
	 * {@link #setWorkspaceTargetDefinition(ITargetDefinition, String, boolean)} to
	 * activate a target together with its handle.
	 *
	 * @param target
	 *            the new workspace target definition
	 * @param asyncEvents
	 *            to notify listener asynchronously
	 */
	public void setWorkspaceTargetDefinition(ITargetDefinition target, boolean asyncEvents) {
		ITargetDefinition oldTarget = fWorkspaceTarget.getAndSet(target);
		refreshActiveTargetFilePath(target);
		if (!Objects.equals(oldTarget, target)) {
			notifyEvent(TargetEvents.TOPIC_WORKSPACE_TARGET_CHANGED, target, asyncEvents);
		}
	}

	/**
	 * Sets the workspace target and stores its handle memento under the lock that
	 * guards {@link #getWorkspaceTargetDefinition()}, so that method never observes
	 * a target and a memento that disagree.
	 *
	 * @return <code>true</code> if a different target was replaced
	 */
	public boolean setWorkspaceTargetDefinition(ITargetDefinition target, String memento, boolean asyncEvents) {
		ITargetDefinition oldTarget;
		synchronized (this) {
			// Must be set before the preference so listeners can react
			oldTarget = fWorkspaceTarget.getAndSet(target);
			refreshActiveTargetFilePath(target);
			storeWorkspaceTargetHandle(memento);
		}
		boolean changed = !Objects.equals(oldTarget, target);
		if (changed) {
			notifyEvent(TargetEvents.TOPIC_WORKSPACE_TARGET_CHANGED, target, asyncEvents);
		}
		return changed;
	}

	/**
	 * Re-stores the memento of the given target if it still is the workspace
	 * target, so that preference listeners react to it being re-resolved. Leaves
	 * the stored target alone and fires no target-changed event.
	 *
	 * @return <code>true</code> if the memento was re-stored
	 */
	public synchronized boolean refreshWorkspaceTargetHandle(ITargetDefinition target) throws CoreException {
		if (fWorkspaceTarget.get() != target) {
			return false;
		}
		String memento = target.getHandle().getMemento();
		PDEPreferencesManager preferences = PDECore.getDefault().getPreferencesManager();
		if (!Objects.equals(memento, preferences.getString(ICoreConstants.WORKSPACE_TARGET_HANDLE))) {
			return false;
		}
		storeWorkspaceTargetHandle(memento);
		return true;
	}

	/** Must be called while synchronized on this service. */
	private void storeWorkspaceTargetHandle(String memento) {
		PDEPreferencesManager preferences = PDECore.getDefault().getPreferencesManager();
		// Clear first so that listeners still see a change when the same target was
		// modified or re-resolved - see TargetStatus
		if (memento.equals(preferences.getString(ICoreConstants.WORKSPACE_TARGET_HANDLE))) {
			preferences.setValue(ICoreConstants.WORKSPACE_TARGET_HANDLE, ""); //$NON-NLS-1$
		}
		preferences.setValue(ICoreConstants.WORKSPACE_TARGET_HANDLE, memento);
	}

	private void refreshActiveTargetFilePath(ITargetDefinition target) {
		if (target != null && target.getHandle() instanceof WorkspaceFileTargetHandle wsHandle) {
			fActiveTargetFilePath = wsHandle.getTargetFile().getFullPath();
		} else {
			fActiveTargetFilePath = null;
		}
	}

	/**
	 * Starts watching the active target's backing file and reloads if it changed
	 * since the last session.
	 */
	public void start() {
		if (fActiveTargetFileListener != null) {
			return;
		}
		// Seed from the stored handle: the workspace target is loaded lazily, so
		// waiting for setWorkspaceTargetDefinition() would leave the watch inert.
		try {
			ITargetHandle handle = getWorkspaceTargetHandle();
			if (handle instanceof WorkspaceFileTargetHandle wsHandle) {
				fActiveTargetFilePath = wsHandle.getTargetFile().getFullPath();
			}
		} catch (CoreException e) {
			PDECore.log(e);
		}
		fActiveTargetFileListener = this::onResourceChanged;
		ResourcesPlugin.getWorkspace().addResourceChangeListener(fActiveTargetFileListener,
				IResourceChangeEvent.POST_CHANGE);
		reloadIfActiveTargetFileChangedSinceLastSession();
	}

	/**
	 * Reloads if the active target's backing file changed since its last load
	 * (e.g. a {@code git pull} while the IDE was closed), which resource deltas
	 * cannot detect.
	 */
	private void reloadIfActiveTargetFileChangedSinceLastSession() {
		if (!isAutoReloadEnabled()) {
			return;
		}
		try {
			ITargetHandle handle = getWorkspaceTargetHandle();
			File file = backingFile(handle);
			if (file == null || !file.isFile()) {
				return;
			}
			PDEPreferencesManager preferences = PDECore.getDefault().getPreferencesManager();
			String storedStamp = preferences.getString(ICoreConstants.WORKSPACE_TARGET_FILE_STAMP);
			if (storedStamp == null || storedStamp.isEmpty()) {
				// No baseline yet (first run, or older workspace). Don't trigger a
				// reload here; the next explicit load will record the stamp.
				return;
			}
			long previousStamp;
			try {
				previousStamp = Long.parseLong(storedStamp);
			} catch (NumberFormatException e) {
				return;
			}
			long currentStamp = file.lastModified();
			if (currentStamp != 0 && currentStamp != previousStamp) {
				scheduleReload();
			}
		} catch (CoreException e) {
			PDECore.log(e);
		}
	}

	/** Schedules a reload, coalescing calls within {@link #RELOAD_COALESCE_DELAY_MS}. */
	private void scheduleReload() {
		if (!isAutoReloadEnabled()) {
			return;
		}
		fReloadJob.cancel();
		fReloadJob.schedule(RELOAD_COALESCE_DELAY_MS);
	}

	/**
	 * Whether the user opted in to reloading the target when its file changes.
	 * Checked before any other work so the feature costs nothing when disabled.
	 */
	private static boolean isAutoReloadEnabled() {
		return PDECore.getDefault().getPreferencesManager().getBoolean(ICoreConstants.AUTO_RELOAD_TARGET_ON_CHANGE);
	}

	/**
	 * Loads the given target as the target platform, superseding a previous
	 * automatic reload. Deliberately not {@link LoadTargetDefinitionJob#load},
	 * which runs as a user job and cancels every load in flight: an automatic
	 * reload must stay in the background and must not abort one the user started.
	 */
	private void reload(ITargetDefinition target) {
		Job job = new LoadTargetDefinitionJob(target);
		job.setUser(false);
		job.setRule(TargetResolveSchedulingRule.forHandle(target.getHandle()));
		Job previous = fRunningReload.getAndSet(job);
		if (previous != null) {
			previous.cancel();
		}
		job.schedule();
	}

	/**
	 * Returns the on-disk file backing the handle, or {@code null} for handles
	 * that are not file-backed.
	 */
	public static File backingFile(ITargetHandle handle) {
		if (handle instanceof WorkspaceFileTargetHandle wsHandle) {
			IPath location = wsHandle.getTargetFile().getLocation();
			return location == null ? null : location.toFile();
		}
		if (handle instanceof ExternalFileTargetHandle extHandle) {
			return URIUtil.toFile(extHandle.getLocation());
		}
		return null;
	}

	public void stop() {
		if (fActiveTargetFileListener != null) {
			ResourcesPlugin.getWorkspace().removeResourceChangeListener(fActiveTargetFileListener);
			fActiveTargetFileListener = null;
		}
		fReloadJob.cancel();
		Job running = fRunningReload.getAndSet(null);
		if (running != null) {
			running.cancel();
		}
	}

	private void onResourceChanged(IResourceChangeEvent event) {
		IPath path = fActiveTargetFilePath;
		if (path == null || event.getDelta() == null || !isAutoReloadEnabled()) {
			return;
		}
		IResourceDelta delta = event.getDelta().findMember(path);
		if (delta == null) {
			return;
		}
		// ADDED covers a delete+recreate at the same path, e.g. a branch switch.
		boolean changed = delta.getKind() == IResourceDelta.ADDED || (delta.getKind() == IResourceDelta.CHANGED
				&& (delta.getFlags() & IResourceDelta.CONTENT) != 0);
		if (!changed) {
			return;
		}
		scheduleReload();
	}

	public static void scheduleEvent(String topic, Object data) {
		notifyEvent(topic, data, true);
	}

	private static void notifyEvent(String topic, Object data, boolean asyncEvents) {
		IEclipseContext context = EclipseContextFactory.getServiceContext(PDECore.getDefault().getBundleContext());
		IEventBroker broker = context.get(IEventBroker.class);
		if (broker != null) {
			if (asyncEvents) {
				broker.post(topic, data);
			} else {
				broker.send(topic, data);
			}
		}
	}

	/**
	 * Sets active target definition handle if not yet set. If an existing target
	 * definition corresponds to workspace target settings, it is selected as the
	 * active target. If there are no targets that correspond to workspace settings
	 * a new definition is created.
	 */
	private void initDefaultTargetPlatformDefinition() {
		PDEPreferencesManager preferenceManager = PDECore.getDefault().getPreferencesManager();
		String memento = preferenceManager.getString(ICoreConstants.WORKSPACE_TARGET_HANDLE);
		if (removeInvalidTargetMementoInPreference(preferenceManager, memento)) {
			memento = preferenceManager.getString(ICoreConstants.WORKSPACE_TARGET_HANDLE);
		}
		if (memento == null || memento.equals("")) { //$NON-NLS-1$
			try {
				if (PDECore.DEBUG_MODEL) {
					System.out.println("No target platform memento, add default target."); //$NON-NLS-1$
				}

				// Add default target
				ITargetDefinition defaultTarget = newDefaultTarget();
				defaultTarget.setName(Messages.TargetPlatformService_7);
				saveTargetDefinition(defaultTarget);


				// Set active platform
				PDEPreferencesManager preferences = PDECore.getDefault().getPreferencesManager();
				ITargetHandle active = defaultTarget.getHandle();
				preferences.setValue(ICoreConstants.WORKSPACE_TARGET_HANDLE, active.getMemento());
			} catch (CoreException e) {
				PDECore.log(e);
			}
		}
	}

	private boolean removeInvalidTargetMementoInPreference(PDEPreferencesManager preferenceManager, String memento) {
		// check if preference entry points to valid target
		if (memento != null && !memento.equals("")  && !memento.equals(ICoreConstants.NO_TARGET)) { //$NON-NLS-1$
			ITargetHandle handle;
			try {
				handle = getTarget(memento);
				if (!handle.exists()) {
					// preferences points to invalid target definition remove preference entry
					preferenceManager.setValueOrRemove(ICoreConstants.WORKSPACE_TARGET_HANDLE,
							preferenceManager.getDefaultString(ICoreConstants.WORKSPACE_TARGET_HANDLE));
					preferenceManager.flush();
					return true;
				}
			} catch (CoreException | BackingStoreException e) {
				PDECore.log(e);
			}

		}
		return false;
	}

	@Override
	public void copyTargetDefinition(ITargetDefinition from, ITargetDefinition to) throws CoreException {
		ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
		((TargetDefinition) from).write(outputStream);
		ByteArrayInputStream inputStream = new ByteArrayInputStream(outputStream.toByteArray());
		((TargetDefinition) to).setContents(inputStream);
	}

	@Override
	public void loadTargetDefinition(ITargetDefinition definition, String targetExtensionId) throws CoreException {
		IConfigurationElement elem = PDECore.getDefault().getTargetProfileManager().getTarget(targetExtensionId);
		if (elem == null) {
			throw new CoreException(Status.error(NLS.bind(Messages.TargetPlatformService_2, targetExtensionId)));
		}
		String path = elem.getAttribute("definition"); //$NON-NLS-1$
		String symbolicName = elem.getDeclaringExtension().getContributor().getName();
		URL url = TargetDefinitionManager.getResourceURL(symbolicName, path);
		if (url != null) {
			try {
				((TargetDefinition) definition).setContents(new BufferedInputStream(url.openStream()));
			} catch (IOException e) {
				throw new CoreException(Status.error(NLS.bind(Messages.TargetPlatformService_3, path), e));
			}
		} else {
			throw new CoreException(Status.error(NLS.bind(Messages.TargetPlatformService_4, path)));
		}
	}

	@Override
	public ITargetDefinition newDefaultTarget() {
		ITargetDefinition target = newTarget();
		Location configArea = Platform.getConfigurationLocation();
		String configLocation = null;
		if (configArea != null) {
			configLocation = configArea.getURL().getFile();
		}
		if (configLocation != null) {
			Location location = Platform.getInstallLocation();
			if (location != null) {
				URL url = location.getURL();
				if (url != null) {
					IPath installPath = IPath.fromOSString(url.getFile());
					IPath configPath = IPath.fromOSString(configLocation);
					if (installPath.isPrefixOf(configPath)) {
						// if it is the default configuration area, do not specify explicitly
						configPath = configPath.removeFirstSegments(installPath.segmentCount());
						configPath = configPath.setDevice(null);
						if (configPath.segmentCount() == 1 && configPath.lastSegment().equals("configuration")) { //$NON-NLS-1$
							configLocation = null;
						}
					}
				}
			}
		}
		ITargetLocation container = newProfileLocation("${eclipse_home}", configLocation); //$NON-NLS-1$
		target.setTargetLocations(new ITargetLocation[] {container});
		target.setName(Messages.TargetPlatformService_7);

		// initialize environment with default settings
		target.setArch(Platform.getOSArch());
		target.setOS(Platform.getOS());
		target.setWS(Platform.getWS());
		target.setNL(Platform.getNL());

		// initialize vm arguments from the default container
		ITargetLocation[] containers = target.getTargetLocations();
		Job job = new Job(Messages.TargetPlatformService_6) {
			@Override
			public IStatus run(IProgressMonitor monitor) {
				fVMArguments = getVMArguments(containers);
				return Status.OK_STATUS;
			}
		};
		job.addJobChangeListener(new JobChangeAdapter() {
			@Override
			public void done(org.eclipse.core.runtime.jobs.IJobChangeEvent event) {
				if (fVMArguments != null) {
					target.setVMArguments(fVMArguments.toString().trim());
				}

			}
		});
		job.schedule();

		return target;
	}

	private StringBuilder getVMArguments(ITargetLocation[] containers) {
		StringBuilder arguments = new StringBuilder(""); //$NON-NLS-1$
		if (containers != null) {
			for (ITargetLocation container : containers) {
				String[] vmargs = container.getVMArguments();
				if (vmargs == null) {
					continue;
				}
				for (String vmarg : vmargs) {
					arguments.append(vmarg).append(' ');
				}
			}
		}
		return arguments;
	}
	@Override
	public IStatus compareWithTargetPlatform(ITargetDefinition target) throws CoreException {
		if (!target.isResolved()) {
			return null;
		}

		// Get the current models from the target platform
		IPluginModelBase[] models = PDECore.getDefault().getModelManager().getExternalModels();
		Set<File> allFilesAtLocations = new HashSet<>(models.length);
		Map<File, IPluginModelBase> stateLocations = new LinkedHashMap<>(models.length);
		for (IPluginModelBase base : models) {
			allFilesAtLocations.add(new File(base.getInstallLocation()));
			stateLocations.put(new File(base.getInstallLocation()), base);
		}

		// Compare the platform bundles against the definition ones and collect any missing bundles
		MultiStatus multi = new MultiStatus(PDECore.PLUGIN_ID, 0, "", null); //$NON-NLS-1$
		TargetBundle[] bundles = target.getAllBundles();
		Set<NameVersionDescriptor> alreadyConsidered = new HashSet<>(bundles.length);
		for (TargetBundle bundle : bundles) {
			BundleInfo info = bundle.getBundleInfo();
			File file = URIUtil.toFile(info.getLocation());
			String location = file.getAbsolutePath();
			File fileAtLocation = new File(location);
			stateLocations.remove(fileAtLocation);
			NameVersionDescriptor desc = new NameVersionDescriptor(info.getSymbolicName(), info.getVersion());
			if (!alreadyConsidered.contains(desc)) {
				alreadyConsidered.add(desc);
				// ignore duplicates (symbolic name & version)
				if (!allFilesAtLocations.contains(fileAtLocation)) {
					// it's not in the state... if it's not really in the target either (missing) this
					// is not an error
					IStatus status = bundle.getStatus();
					if (status.isOK() || (status.getCode() != TargetBundle.STATUS_PLUGIN_DOES_NOT_EXIST && status.getCode() != TargetBundle.STATUS_FEATURE_DOES_NOT_EXIST && status.getCode() != TargetBundle.STATUS_VERSION_DOES_NOT_EXIST)) {
						// its in the target, missing in the state
						IStatus s = new Status(IStatus.WARNING, PDECore.PLUGIN_ID, ITargetPlatformService.STATUS_MISSING_FROM_TARGET_PLATFORM, bundle.getBundleInfo().getSymbolicName(), null);
						multi.add(s);
					}
				}
			}
		}

		// Anything left over is in the state and not the target (have been removed from the target)
		Iterator<IPluginModelBase> iterator = stateLocations.values().iterator();
		while (iterator.hasNext()) {
			IPluginModelBase model = iterator.next();
			IStatus status = new Status(IStatus.WARNING, PDECore.PLUGIN_ID, ITargetPlatformService.STATUS_MISSING_FROM_TARGET_DEFINITION, model.getPluginBase().getId(), null);
			multi.add(status);
		}

		if (multi.isOK()) {
			return Status.OK_STATUS;
		}
		return multi;

	}

	@Override
	public ITargetLocation newIULocation(IInstallableUnit[] units, URI[] repositories, int resolutionFlags) {
		Stream<UnitDeclaration> ius = Arrays.stream(units)
				.map(iu -> UnitDeclaration.create(iu.getId(), iu.getVersion()));
		return createIUBundleContainer(ius, repositories, resolutionFlags);
	}

	@Override
	public ITargetLocation newIULocation(String[] unitIds, String[] versions, URI[] repositories, int resolutionFlags) {
		if (unitIds.length != versions.length) {
			throw new IllegalArgumentException("Units and versions must have the same length"); //$NON-NLS-1$
		}
		Stream<UnitDeclaration> ius = IntStream.range(0, unitIds.length)
				.mapToObj(i -> UnitDeclaration.parse(unitIds[i], versions[i]));
		return createIUBundleContainer(ius, repositories, resolutionFlags);
	}

	private ITargetLocation createIUBundleContainer(Stream<UnitDeclaration> ius, URI[] repos, int resolutionFlags) {
		return new IUBundleContainer(ius.toList(), repos == null ? List.of() : List.of(repos), resolutionFlags);
	}

}

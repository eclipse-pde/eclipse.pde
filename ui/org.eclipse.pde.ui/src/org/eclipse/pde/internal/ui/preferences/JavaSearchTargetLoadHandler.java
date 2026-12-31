/*******************************************************************************
 * Copyright (c) 2026 Vector Informatik GmbH and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.pde.internal.ui.preferences;

import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.pde.core.target.ITargetDefinition;
import org.eclipse.pde.internal.core.target.TargetPlatformService;
import org.eclipse.pde.internal.ui.IPreferenceConstants;
import org.eclipse.pde.internal.ui.PDEPlugin;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventConstants;
import org.osgi.service.event.EventHandler;

/**
 * Updates Java search after every load of a target platform if the user chose to
 * include all plug-ins from the target. Registered as a service, so that it also
 * handles targets that are loaded before PDE UI is activated.
 */
@Component(property = EventConstants.EVENT_TOPIC + "=" + TargetPlatformService.TOPIC_WORKSPACE_TARGET_LOADED)
public class JavaSearchTargetLoadHandler implements EventHandler {

	@Override
	public void handleEvent(Event event) {
		if (event.getProperty(IEventBroker.DATA) instanceof ITargetDefinition target
				&& PDEPlugin.getDefault().getPreferenceManager().getBoolean(IPreferenceConstants.ADD_TO_JAVA_SEARCH)) {
			AddToJavaSearchJob.synchWithTarget(target);
		}
	}

}

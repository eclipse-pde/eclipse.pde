package ds.annotations.test2;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;

@Component
public class ActivateConstructorComponent {

	@Activate
	public ActivateConstructorComponent() {
	}
}

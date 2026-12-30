package com.baylorgenetics.core.logger;

import java.util.UUID;

public interface LogEvent {
	public UUID getUUID();

	public long eventDate();

}

package com.baylorgenetics.core.logger;

import java.util.Collection;

public interface LogRepository {
	public void storeLogs(Collection<LogEvent> events);
}

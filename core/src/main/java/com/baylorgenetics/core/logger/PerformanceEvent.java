package com.baylorgenetics.core.logger;

import java.io.Serializable;
import java.util.UUID;

public class PerformanceEvent implements LogEvent, Serializable {

	public UUID getUuid() {
		return uuid;
	}

	public void setUuid(UUID uuid) {
		this.uuid = uuid;
	}

	public UUID getProcUUID() {
		return procUUID;
	}

	public void setProcUUID(UUID procUUID) {
		this.procUUID = procUUID;
	}

	public long getEventDate() {
		return eventDate;
	}

	public void setEventDate(long eventDate) {
		this.eventDate = eventDate;
	}

	public long getEndDate() {
		return endDate;
	}

	public void setEndDate(long endDate) {
		this.endDate = endDate;
	}

	public String getProcessName() {
		return processName;
	}

	public void setProcessName(String processName) {
		this.processName = processName;
	}

	public String getStack() {
		return stack;
	}

	public void setStack(String stack) {
		this.stack = stack;
	}

	public int getInvocationCount() {
		return invocationCount;
	}

	public void setInvocationCount(int invocationCount) {
		this.invocationCount = invocationCount;
	}

	public int getUnitsProcessed() {
		return unitsProcessed;
	}

	public void setUnitsProcessed(int unitsProcessed) {
		this.unitsProcessed = unitsProcessed;
	}

	public int getRunningTime() {
		return runningTime;
	}

	public void setRunningTime(int runningTime) {
		this.runningTime = runningTime;
	}

	UUID uuid = UUID.randomUUID();
	UUID procUUID;
	long eventDate;
	public long endDate;
	public String processName;
	public String stack;
	int invocationCount;
	int unitsProcessed;
	int runningTime;

	@Override
	public UUID getUUID() {
		return uuid;
	}

	@Override
	public long eventDate() {
		return eventDate;
	}

}

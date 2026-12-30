package com.baylorgenetics.core.logger;

import java.io.Serializable;
import java.util.UUID;

public class ProcessEvent implements LogEvent, Serializable {

	private UUID uuid;
	private long eventDate;
	private long endDate;
	private String name;
	private String thread;
	private String host;

	public UUID getUuid() {
		return uuid;
	}

	public void setUuid(UUID uuid) {
		this.uuid = uuid;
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

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getThread() {
		return thread;
	}

	public void setThread(String thread) {
		this.thread = thread;
	}

	public String getHost() {
		return host;
	}

	public void setHost(String host) {
		this.host = host;
	}

	@Override
	public UUID getUUID() {
		return uuid;
	}

	@Override
	public long eventDate() {
		return eventDate;
	}

}

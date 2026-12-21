package com.baylorgenetics.core.logger;

import java.io.Serializable;
import java.util.UUID;

public class Log4jLogEvent implements LogEvent, Serializable {
	UUID uuid = UUID.randomUUID();
	UUID procUUID;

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

	public String getMessage() {
		return message;
	}

	public void setMessage(String message) {
		this.message = message;
	}

	public String getStackTrace() {
		return stackTrace;
	}

	public void setStackTrace(String stackTrace) {
		this.stackTrace = stackTrace;
	}

	public String getClassName() {
		return className;
	}

	public void setClassName(String className) {
		this.className = className;
	}

	public String getMethodName() {
		return methodName;
	}

	public void setMethodName(String methodName) {
		this.methodName = methodName;
	}

	public int getLineNumber() {
		return lineNumber;
	}

	public void setLineNumber(int lineNumber) {
		this.lineNumber = lineNumber;
	}

	public String getLevel() {
		return level;
	}

	public void setLevel(String level) {
		this.level = level;
	}

	public String getCategory() {
		return category;
	}

	public void setCategory(String category) {
		this.category = category;
	}

	long eventDate;
	String message;
	String stackTrace;
	String className;
	String methodName;
	int lineNumber;
	String level;
	String category;

	@Override
	public UUID getUUID() {
		return uuid;
	}

	@Override
	public long eventDate() {
		return eventDate;
	}

}

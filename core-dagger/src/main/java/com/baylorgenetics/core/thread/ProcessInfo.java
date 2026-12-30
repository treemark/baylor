package com.baylorgenetics.core.thread;

import java.util.UUID;

import com.baylorgenetics.core.bean.BeanUtils;
import com.baylorgenetics.core.perf.StackAwareStopWatch;
import lombok.Data;

@Data
public class ProcessInfo {

	private UUID uuid = UUID.randomUUID();
	private long eventDate;
	private long endDate;
	private String name;
	private Thread thread;
	private StackAwareStopWatch stopWatch;
	private String host;
	private long lastTick;
	private int tickCount;
	boolean stalled = false;
	boolean stallAlert = true;
	boolean active=false;

	public UUID getUUID() {
		return uuid;
	}

	public long eventDate() {
		return eventDate;
	}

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

	public Thread getThread() {
		return thread;
	}

	public void setThread(Thread thread) {
		this.thread = thread;
	}

	public StackAwareStopWatch getStopWatch() {
		return stopWatch;
	}

	public void setStopWatch(StackAwareStopWatch stopWatch) {
		this.stopWatch = stopWatch;
	}

	public String getHost() {
		return host;
	}

	public void setHost(String host) {
		this.host = host;
	}

	public String getTimeSinceTick() {
		return toHoursMinutesSeconds(System.currentTimeMillis() - lastTick);
	}

	public String getTimeSinceStart() {
		return toHoursMinutesSeconds(System.currentTimeMillis() - eventDate);
	}

	public String toString() {
		StringBuffer sb = new StringBuffer(BeanUtils.toStringViaGetters((this)));
		if (thread != null) {
			sb.append("\nComplete Stack: " + thread.getState() + "\n");
			for (StackTraceElement ele : thread.getStackTrace()) {
				sb.append("\t").append(ele.toString()).append("\n");
			}
		}
		return sb.toString();
	}

	public void registerTick() {
		this.setLastTick(System.currentTimeMillis());
		this.tickCount++;

	}

	public long getLastTick() {
		return lastTick;
	}

	public void setLastTick(long lastTick) {
		this.lastTick = lastTick;
	}

	String toHoursMinutesSeconds(long millis) {
		long hours = millis / (1000 * 60 * 60);
		long hoursMod = millis % (1000 * 60 * 60);
		long mins = hoursMod / (1000 * 60);
		long minsMod = hoursMod % (1000 * 60);
		long sec = minsMod / (1000);
		long secMod = minsMod % (1000);
		long msec = secMod;
		return hours + " hours " + mins + " minutes " + sec + "." + msec + " seconds";
	}

	public void disableStallWarning() {
		this.stallAlert = false;

	}
}

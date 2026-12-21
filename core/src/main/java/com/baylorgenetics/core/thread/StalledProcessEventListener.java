package com.baylorgenetics.core.thread;

public interface StalledProcessEventListener {
	public void onStall(ProcessInfo event);
}

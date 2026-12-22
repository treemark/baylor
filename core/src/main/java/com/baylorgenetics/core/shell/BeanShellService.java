package com.baylorgenetics.core.shell;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.ServerSocket;

import javax.annotation.PostConstruct;
import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.registry.ImplementationRegistry;

import bsh.Interpreter;
import net.wimpi.telnetd.BootException;

@Singleton
public class BeanShellService implements LifeCycleListener {

	Logger logger = LoggerFactory.getLogger(this.getClass());

	// @Inject
	// ObjectGraphHolder holder;

	@Inject
	BeanShellService(ImplementationRegistry reg) {
		reg.register(this);
	}

	@Inject
	BeanShellSessiond sessiond;

	Interpreter i;

	boolean started = false;

	int MIN_PORT_NUMBER = 1234;
	int MAX_PORT_NUMBER = 2000;

	private boolean available(int port) {
		if (port < MIN_PORT_NUMBER || port > MAX_PORT_NUMBER) {
			throw new IllegalArgumentException("Invalid start port: " + port);
		}

		ServerSocket ss = null;
		DatagramSocket ds = null;
		try {
			ss = new ServerSocket(port);
			ss.setReuseAddress(true);
			ds = new DatagramSocket(port);
			ds.setReuseAddress(true);
			return true;
		} catch (IOException e) {
		} finally {
			if (ds != null) {
				ds.close();
			}

			if (ss != null) {
				try {
					ss.close();
				} catch (IOException e) {
				}
			}
		}

		return false;
	}

	public int findAvailablePort() {
		for (int i = MIN_PORT_NUMBER; i < MAX_PORT_NUMBER; i++) {
			if (available(i))
				return i;
		}
		return -1;
	}

	@PostConstruct
	public void startShell() throws IOException, BootException {
		try {
			if (!started) {
				i = new Interpreter();
				// i.set("objGraph", holder); // Provide a reference to your app
//				int port = sessiond.ss.
//				i.set("portnum", port);
				i.eval("setAccessibility(true)"); // turn off access restrictions
				sessiond.setNameSpace(i.getNameSpace());
				sessiond.start();
//				logger.info("Started beanshell on port: " + port);
				started = true;

			}
		} catch (Exception e) {
			logger.error("Failed to start shell", e);
		}
	}

	/** True once the telnetd-backed interactive shell has been started. */
	public boolean isStarted() {
		return started;
	}

	@Override
	public void onStartup() {
		if (!CoreProfile.shellEnabled()) {
			logger.info("BeanShell shell disabled (set {}=true to enable)", CoreProfile.SHELL_ENABLED_PROPERTY);
			return;
		}
		try {
			startShell();
		} catch (Exception e) {
			logger.error("failed to start shell", e);

		}
	}

}

package com.baylorgenetics.core.shell;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.thread.CoreThreadPool;
import com.baylorgenetics.core.registry.ImplementationList;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.shell.BeanShellSessiond.SessiondConnection;

@Singleton
public class ShellOut {

	@Inject
	ImplementationList<SessiondConnection> activeConnections;

	@Inject
	CoreThreadPool executor;

	Logger logger = LoggerFactory.getLogger(this.getClass());

	@Inject
	public ShellOut(ImplementationRegistry reg) {
		reg.register(this);
	}

	public void println(String string) {
		Runnable r = new Runnable() {

			@Override
			public void run() {
				for (SessiondConnection conn : activeConnections) {
					try {
						conn.out.println(string);
					} catch (Exception e) {
						logger.error("Failed to send msg", e);
					}
				}
			}

		};
		executor.execute(r);
	}

}

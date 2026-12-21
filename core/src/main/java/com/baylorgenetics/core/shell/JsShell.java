package com.baylorgenetics.core.shell;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.Reader;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import javax.security.auth.login.LoginException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.EcmaError;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.ImporterTopLevel;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.WrappedException;

import net.wimpi.telnetd.BootException;
import net.wimpi.telnetd.TelnetD;
import net.wimpi.telnetd.io.BasicTerminalIO;
import net.wimpi.telnetd.io.toolkit.BufferOverflowException;
import net.wimpi.telnetd.io.toolkit.Editfield;
import net.wimpi.telnetd.io.toolkit.InputFilter;
import net.wimpi.telnetd.net.Connection;
import net.wimpi.telnetd.net.ConnectionData;
import net.wimpi.telnetd.net.ConnectionEvent;
import net.wimpi.telnetd.shell.Shell;

/**
 * 
 */
public class JsShell implements Shell {

	public JsShell() {
	}

	static Logger logger = LoggerFactory.getLogger(JsShell.class);
	private Connection m_Connection;

	private BasicTerminalIO m_IO;

	Editfield edit;
	List<String> history = new LinkedList<String>();
	int history_index = 0;

	static Map<String, Object> environment = new HashMap<String, Object>();

	/**
	 * Method that runs a shell
	 * 
	 * @param con
	 *            Connection that runs the shell.
	 */
	public void run(Connection con) {
		ClassLoader cl = JsShell.class.getClassLoader();
		try {
			m_Connection = con;
			ConnectionData cd = m_Connection.getConnectionData();
			logger.info("Connection from: " + cd.getHostAddress());
			// mycon.setNextShell("nothing");
			m_IO = m_Connection.getTerminalIO();
			edit = new Editfield(m_IO, "general", 1024 * 10);
			InputFilter ipf = new JsInputFilter();
			edit.registerInputFilter(ipf);
			// dont forget to register listener
			m_Connection.addConnectionListener(this);

			// clear the screen and start from zero
			m_IO.eraseScreen();
			m_IO.homeCursor();

			boolean done = false;
			int count = 0;

			Context cx = Context.enter();
			startShell(cx);
			// We just read any key
			m_IO.homeCursor();
			m_IO.eraseScreen();
			// m_IO.write("Goodbye! " + username + " \r\n\r\n");
			m_IO.flush();

		} catch (Exception ex) {
			logger.error("run()", ex);
		}
	}

	private boolean authenticate() throws IOException, LoginException {
		return true;
	}

	private String prompt(String prompt) throws IOException {
		return prompt(prompt, true);
	}

	private class JsInputFilter implements InputFilter {
		public int filterInput(int key) throws IOException {
			// logger.info(key);
			if (key == 1302) {
				return 1303;
			}

			if (key == 1001) {

				if (history.size() > 0) {
					try {

						clear();
						edit.setValue(accessHistory(-1).replaceAll("\\n", ""));
						// m_IO.moveUp(1);

					} catch (BufferOverflowException e) {
						e.printStackTrace();
					}
				}
				return InputFilter.INPUT_INVALID;
			} else if (key == 1002) {

				if (history.size() > 0) {
					try {

						clear();
						edit.setValue(accessHistory(1));
						m_IO.moveUp(1);
					} catch (BufferOverflowException e) {
						e.printStackTrace();
					}
				}
				return InputFilter.INPUT_INVALID;
			} else if (key == 1202) {
				clear();
				return InputFilter.INPUT_INVALID;
			}
			return key;

		}

	}

	private void clear() {
		try {
			int len = edit.getValue().length();
			m_IO.moveLeft(len);
			for (int i = 0; i < len; i++) {
				m_IO.write(' ');
			}
			m_IO.moveUp(0);

			edit.setValue("");
			m_IO.flush();
		} catch (IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		} catch (BufferOverflowException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}

	}

	private String prompt(String prompt, boolean echo) throws IOException {
		m_IO.write(prompt);

		edit.setPasswordField(!echo);

		edit.run();
		String value = edit.getValue();
		edit.clear();
		if (echo)
			m_IO.write(value);

		m_IO.write("\n");
		return value.toString().replaceAll("[^\\x20-\\x7E]", "");
	}

	private String accessHistory(int relpos) {
		history_index = (history_index + relpos) % history.size();
		if (history_index < 0) {
			history_index = history.size() + history_index;
		}
		// logger.info(history_index);
		return history.get(history_index);
	}

	// this implements the ConnectionListener!
	public void connectionTimedOut(ConnectionEvent ce) {
		try {
			m_IO.write("CONNECTION_TIMEDOUT");
			m_IO.flush();
			// close connection
			m_Connection.close();
		} catch (Exception ex) {
			logger.error("connectionTimedOut()", ex);
		}
	}// connectionTimedOut

	public void connectionIdle(ConnectionEvent ce) {
		try {
			m_IO.write("CONNECTION_IDLE");
			m_IO.flush();
		} catch (IOException e) {
			logger.error("connectionIdle()", e);
		}

	}// connectionIdle

	public void connectionLogoutRequest(ConnectionEvent ce) {
		try {
			m_IO.write("CONNECTION_LOGOUTREQUEST");
			m_IO.flush();
		} catch (Exception ex) {
			logger.error("connectionLogoutRequest()", ex);
		}
	}// connectionLogout

	public void connectionSentBreak(ConnectionEvent ce) {
		try {
			m_IO.write("CONNECTION_BREAK");
			m_IO.flush();
		} catch (Exception ex) {
			logger.error("connectionSentBreak()", ex);
		}
	}// connectionSentBreak

	// public static Shell createShell() {
	// return new JsShell();
	// }

	public static void main(String args[]) throws IOException, BootException {
		// BasicConfigurator.configure();
		TelnetD telnet = init("/com/rez1/common/jshell/");
		telnet.start();
	}

	static String propertyPackage;

	public static TelnetD init(String propertyPackage) throws IOException, BootException {
		JsShell.propertyPackage = propertyPackage;
		Properties props = new Properties();
		InputStream in = JsShell.class.getResourceAsStream(propertyPackage + "telnetd.properties");
		if (in == null)
			in = JsShell.class.getResourceAsStream("/assets/telnetd.properties");
		props.load(in);
		return TelnetD.createTelnetD(props);
	}

	public static Shell createShell() {
		return new JsShell();
	}

	public void startShell(Context cx) throws Exception {

		Scriptable scope = new ImporterTopLevel(cx);

		// JSLoggerWrapper logwrap = new JSLoggerWrapper(logger);
		// ScriptableObject.putProperty(scope, "logger", logwrap);
		ScriptableObject.putProperty(scope, "out", m_IO);
		for (Map.Entry<String, Object> entry : environment.entrySet()) {
			ScriptableObject.putProperty(scope, entry.getKey(), entry.getValue());
		}
		// BufferedReader in = new BufferedReader(new
		// InputStreamReader(System.in));
		String sourceName = "<stdin>";
		int lineno = 1;
		boolean hitEOF = false;
		try {
			InputStream debugin = this.getClass().getResourceAsStream(propertyPackage + "startup.js");
			if (debugin != null) {
				Reader r = new InputStreamReader(debugin);
				cx.evaluateReader(scope, r, "startup.js", 1, null);
			}
		} catch (Exception e) {
			logger.error("failed to execute startup.js", e);
		}

		String source = "";
		do {
			int startline = lineno;
			try {
				source = "";
				// Collect lines of source to compile.
				String newline = prompt("js> ");
				while (true) {

					if (newline == null) {
						hitEOF = true;
						break;
					}
					if (newline.startsWith("js>")) {
						newline = newline.substring(3);
					}
					source = source + newline + "\n";
					lineno++;
					// Continue collecting as long as more lines
					// are needed to complete the current
					// statement. stringIsCompilableUnit is also
					// true if the source statement will result in
					// any error other than one that might be
					// resolved by appending more source.

					if (cx.stringIsCompilableUnit(source) || source.equals("exit\n")) {
						break;
					} else {
						newline = prompt("");
					}
				}

				if (source.equals("exit\n")) {
					hitEOF = true;
				} else {
					// this.autocatch = true;
					if (!source.trim().equals("")) {
						history.add(source);
						history_index = 0;
					}

					try {
						Object result = cx.evaluateString(scope, source, "on line ", 1, null);
						if (result != Context.getUndefinedValue()) {
							m_IO.write(Context.toString(result));
							m_IO.write('\n');
							m_IO.flush();
						}
					} catch (WrappedException ex) {
						Throwable e = ex.getWrappedException();
						logger.error("Error: ", e);
						m_IO.write(e.getMessage());
						Throwable thrown = e;
						StringWriter stackTrace = new StringWriter();
						PrintWriter pw = new PrintWriter(stackTrace);
						thrown.printStackTrace(pw);
						m_IO.write('\n');
						m_IO.write(stackTrace.toString());
						m_IO.write('\n');
						m_IO.flush();
					} catch (EvaluatorException e) {
						logger.error("Error: ", e);
						m_IO.write(e.getMessage());
						Throwable thrown = e;
						StringWriter stackTrace = new StringWriter();
						PrintWriter pw = new PrintWriter(stackTrace);
						thrown.printStackTrace(pw);
						m_IO.write('\n');
						m_IO.write(stackTrace.toString());
						m_IO.write('\n');
						m_IO.flush();
					} catch (EcmaError e) {
						logger.error("Error: ", e);
						m_IO.write(e.getMessage());
						Throwable thrown = e;
						StringWriter stackTrace = new StringWriter();
						PrintWriter pw = new PrintWriter(stackTrace);
						thrown.printStackTrace(pw);
						m_IO.write('\n');
						m_IO.write(stackTrace.toString());
						m_IO.write('\n');
						m_IO.flush();
					}

				}

			} catch (Throwable ex) {
				hitEOF = true;
				logger.error("Error: ", ex);
				m_IO.write(ex.getMessage());
				Throwable thrown = ex;
				StringWriter stackTrace = new StringWriter();
				PrintWriter pw = new PrintWriter(stackTrace);
				thrown.printStackTrace(pw);
				m_IO.write('\n');
				m_IO.write(stackTrace.toString());
				m_IO.write('\n');
				m_IO.flush();

			}
		} while (!hitEOF);

	}

	public static Map getEnvironmentMap() {
		return environment;
	}

}

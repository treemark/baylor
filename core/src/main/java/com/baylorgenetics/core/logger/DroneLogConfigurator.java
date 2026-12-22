package com.baylorgenetics.core.logger;

import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.pattern.CallerDataConverter;
import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.CoreConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;

import com.baylorgenetics.core.boot.CoreProfile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

//import jdk.internal.net.http.common.Log;
//import org.apache.log4j.*;

public class DroneLogConfigurator {
	static boolean configured = false;
	static Logger logger = LoggerFactory.getLogger(DroneLogConfigurator.class);

	public static class CoreCallerDataConverter extends CallerDataConverter {

		long start = System.nanoTime();

		@Override
		public String convert(ILoggingEvent le) {
			StringBuilder buf = new StringBuilder();
			buf.append(extractFirstParentheses(super.convert(le)));
			return buf.toString();
		}

		protected String getCallerLinePrefix() {
			return "";
		}
		public static String extractFirstParentheses(String input) {
			Pattern pattern = Pattern.compile("\\([^)]*\\)");
			Matcher matcher = pattern.matcher(input);
			if (matcher.find()) {
				return matcher.group(); // Returns the first match including parentheses
			}
			return ""; // No parentheses found
		}
	}

	public synchronized static void configure() {
		configure(CoreProfile.logTarget(), CoreProfile.logLevel());
	}

	/**
	 * @param target {@code stdout} | {@code stderr} | {@code external} (keep the
	 *               application's own logback configuration; nothing is reset)
	 * @param level  root log level, e.g. {@code INFO} or {@code WARN}
	 */
	public synchronized static void configure(String target, String level) {
		if (target != null && CoreProfile.LOG_EXTERNAL.equalsIgnoreCase(target)) {
			configured = true;
			return;
		}
		if (!configured) {
			try {
				configured = true;
				LoggerContext context = (LoggerContext) org.slf4j.LoggerFactory.getILoggerFactory();
				context.reset();
				PatternLayout.defaultConverterMap.put("caller", CoreCallerDataConverter.class.getName());
				PatternLayoutEncoder encoder = new PatternLayoutEncoder();
				encoder.setContext(context);
//			encoder.setPattern("%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] %-5level %logger{36} %caller{1} - %msg%n");
				encoder.setPattern("%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] %-5level %logger{36} %caller{1} - %msg%n");
				encoder.start();


				ConsoleAppender consoleAppender = new ConsoleAppender();
				consoleAppender.setContext(context);
				consoleAppender.setEncoder(encoder);
				consoleAppender.setTarget(CoreProfile.LOG_STDERR.equalsIgnoreCase(target) ? "System.err" : "System.out");
				consoleAppender.start();

				ch.qos.logback.classic.Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
				rootLogger.addAppender(consoleAppender);
				rootLogger.setLevel(Level.toLevel(level, Level.INFO));
			} catch (Exception e) {
				logger.error("Failed to configure logging", e);
			}
		}
	}

	public synchronized static void setLevel( Level newLevel) {
		LoggerContext loggerContext = (LoggerContext) LoggerFactory.getILoggerFactory();
		loggerContext.getLogger(Logger.ROOT_LOGGER_NAME).setLevel(newLevel);
	}

	public synchronized static void setLevel(Class cls, Level newLevel) {
		LoggerContext loggerContext = (LoggerContext) LoggerFactory.getILoggerFactory();
		loggerContext.getLogger(cls).setLevel(newLevel);
	}
	public synchronized static void setLevel(String logname, Level newLevel) {
		LoggerContext loggerContext = (LoggerContext) LoggerFactory.getILoggerFactory();
		loggerContext.getLogger(logname).setLevel(newLevel);
	}
}

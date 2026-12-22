package com.baylorgenetics.core.shell;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map.Entry;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.bean.BeanUtils;
import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.registry.ImplementationList;
import com.baylorgenetics.core.registry.ImplementationRegistry;

import bsh.Interpreter;
import bsh.NameSpace;

/**
 * BeanShell remote session server. Starts instances of bsh for client
 * connections. Note: the sessiond effectively maps all connections to the same
 * interpreter (shared namespace).
 */
@Singleton
public class BeanShellSessiond extends Thread {
    private ServerSocket ss;
    NameSpace globalNameSpace;
    static Logger logger = LoggerFactory.getLogger(BeanShellSessiond.class);

    // @Inject
    // ObjectGraphHolder holder;

    @Inject
    ImplementationRegistry reg;

    @Inject
    ImplementationList<ShellUtility> utilities;

    /*
     * public static void main(String argv[]) throws IOException { new Sessiond(
     * Integer.parseInt(argv[0])).start(); }
     */

    ThreadLocal<SessiondConnection> currentConnection = new ThreadLocal<SessiondConnection>();

    @Inject
    public BeanShellSessiond() {
        if (!CoreProfile.shellEnabled()) {
            logger.info("BeanShell sessiond socket not bound (set {}=true to enable)",
                    CoreProfile.SHELL_ENABLED_PROPERTY);
            return;
        }
        int retries = 0;
        int startPort = 1234;
        while (ss == null && retries < 20)
            try {
                ss = new ServerSocket(startPort);
                logger.info("Started bean shell on port: " + startPort);
            } catch (BindException e) {
                retries++;
                startPort++;
            } catch (IOException e) {
                logger.error("Failed to init shell socket", e);
            }
    }

    @Inject
    ShellOut shellOut;

    public void setNameSpace(NameSpace globalNameSpac) {
        this.globalNameSpace = globalNameSpac;
    }

    public BeanShellSessiond(NameSpace globalNameSpace, int port) throws IOException {
        ss = new ServerSocket(port);
        this.globalNameSpace = globalNameSpace;
    }

    public void run() {
        if (ss == null) {
            logger.warn("BeanShell sessiond started without a bound socket; exiting");
            return;
        }
        try {
            while (true) {
                new SessiondConnection(globalNameSpace, ss.accept()).start();
            }
        } catch (IOException e) {
            System.out.println(e);
        }
    }

    public class SessiondConnection extends Thread {
        NameSpace globalNameSpace;
        Socket client;
        public PrintStream out;
        private Interpreter i;

        SessiondConnection(NameSpace globalNameSpace, Socket client) {
            this.client = client;
            this.globalNameSpace = globalNameSpace;
            reg.register(this);
        }

        public void run() {
            try {
                InputStream in = client.getInputStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(in));
                while (false && !reader.readLine().equals("shellpass")) {

                }

                out = new PrintStream(client.getOutputStream());
                i = new Interpreter(new InputStreamReader(in), out, out, true, globalNameSpace);
                i.setExitOnEOF(false); // don't exit interp
                i.set("t", new ShellTools());
                i.eval("importObject(t)");

                int idx = 0;
                for (ShellUtility util : utilities) {
                    logger.info("Importing shell util: " + util.getClass().getSimpleName());
                    i.set("t" + idx, util);
                    i.eval("importObject(t" + idx + ")");
                    if (util.importStatements() != null)
                        for (String importStmt : util.importStatements())
                            i.eval(importStmt);
                }

                i.run();
            } catch (Exception e) {
                logger.error("Failed to start shell", e);
            }
        }

        public class ShellTools {

            public void sayHello() {
                println("Hello");
            }

            public void println(String o) {
                i.println(o);
            }

            // public Object fromGraph(String clsName) throws ClassNotFoundException {
            // return fromGraph(Class.forName(clsName));
            // }

            // public <T> T fromGraph(Class<T> cls) {
            // return holder.get(cls);
            // }

            public <T> ImplementationList fromReg(Class<T> cls) {
                return reg.getListByClass(cls);
            }

            public <T> T getSingleton(Class<T> cls) {
                return reg.getListByClass(cls).iterator().next();
            }

            public void threadDump() {
                Set<Entry<Thread, StackTraceElement[]>> entries = Thread.getAllStackTraces().entrySet();
                for (Entry<Thread, StackTraceElement[]> entry : entries) {
                    out.println(entry.getKey().getName() + " " + entry.getKey().getState());
                    for (StackTraceElement el : entry.getValue()) {
                        out.println("\t" + el);
                    }
                    out.println("\n");
                }
            }

            public ImplementationRegistry reg() {
                return reg;
            }

            public void p(Object o) {
                if ( o == null)
                    println("null");
                else if (o instanceof String || o instanceof Character || o instanceof Boolean || o instanceof Byte || o instanceof Number)
                    println(o.toString());
                else
                    out.println(BeanUtils.toString(o));
            }

            public void printlnBroadcast(String s) {
                shellOut.println(s);
            }

            public void exit() throws IOException {
                client.close();
            }

            public void shutdown() throws IOException {
                System.exit(0);
            }
        }
    }

}

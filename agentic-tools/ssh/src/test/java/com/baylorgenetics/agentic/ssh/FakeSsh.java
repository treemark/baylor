package com.baylorgenetics.agentic.ssh;

import java.util.Arrays;

/** Test-only process used by SshExecutorTest as a stand-in for ssh. */
public final class FakeSsh {

    private FakeSsh() {
    }

    public static void main(String[] args) throws Exception {
        String all = String.join(" ", args);
        System.out.println("fake-ssh " + all);
        System.err.println("fake-err");
        System.out.flush();
        System.err.flush();
        if (all.contains("SLEEP")) {
            Thread.sleep(30_000L);
        }
        if (all.contains("BIG")) {
            char[] chunk = new char[1024];
            Arrays.fill(chunk, 'x');
            String s = new String(chunk);
            for (int i = 0; i < 1000; i++) {
                System.out.print(s);
            }
            System.out.flush();
        }
        System.exit(all.contains("FAIL") ? 42 : 0);
    }
}

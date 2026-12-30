package com.baylorgenetics.core.util;

import java.util.concurrent.atomic.AtomicLong;

public class RollingAverageTracker {
    private final long[] eventCounts;
    private final int windowSize;
    private int currentIndex = 0;
    private long sum = 0;
    private long lastTimestamp = 0;
    private final long intervalMillis;

    /**
     * @param windowSize number of intervals to keep for the rolling average
     * @param intervalMillis length of each interval in milliseconds
     */
    public RollingAverageTracker(int windowSize, long intervalMillis) {
        this.windowSize = windowSize;
        this.intervalMillis = intervalMillis;
        this.eventCounts = new long[windowSize];
    }

    /**
     * Call this method to record event occurrences. It updates the rolling average by moving the window
     * forward if time has advanced.
     *
     * @param eventCount number of events occurred since last call (typically 1 or more)
     * @param currentTimestampMillis current timestamp in milliseconds
     */
    public synchronized void recordEvents(long eventCount, long currentTimestampMillis) {
        if (lastTimestamp == 0) {
            lastTimestamp = currentTimestampMillis;
        }
        long elapsed = currentTimestampMillis - lastTimestamp;
        // Calculate how many intervals have passed
        long intervalsPassed = elapsed / intervalMillis;

        if (intervalsPassed > 0) {
            // Move window forward for each passed interval, reset those slots
            for (int i = 0; i < Math.min(intervalsPassed, windowSize); i++) {
                sum -= eventCounts[currentIndex];
                eventCounts[currentIndex] = 0;
                currentIndex = (currentIndex + 1) % windowSize;
            }
            lastTimestamp += intervalsPassed * intervalMillis;
        }

        // Add new event count
        eventCounts[currentIndex] += eventCount;
        sum += eventCount;
    }

    /**
     * Returns the rolling average of events per interval over the window size.
     */
    public synchronized double getRollingAverage() {
        return (double) sum / windowSize;
    }

    // Example usage:
    public static void main(String[] args) throws InterruptedException {
        RollingAverageTracker tracker = new RollingAverageTracker(5, 1000); // 5 intervals, 1 second each

        // Simulate events occurring over time
        long start = System.currentTimeMillis();

        tracker.recordEvents(3, start);
        System.out.println("Average after 3 events: " + tracker.getRollingAverage());

        Thread.sleep(1000);
        tracker.recordEvents(5, System.currentTimeMillis());
        System.out.println("Average after 5 events: " + tracker.getRollingAverage());

        Thread.sleep(2000);
        tracker.recordEvents(10, System.currentTimeMillis());
        System.out.println("Average after 10 events: " + tracker.getRollingAverage());

        Thread.sleep(5000);
        tracker.recordEvents(2, System.currentTimeMillis());
        System.out.println("Average after 2 events: " + tracker.getRollingAverage());
    }
}

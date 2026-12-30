package com.baylorgenetics.core.perf;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.Getter;
import org.apache.commons.math3.stat.descriptive.moment.Mean;
import org.apache.commons.math3.stat.descriptive.moment.StandardDeviation;
import org.apache.commons.math3.stat.descriptive.rank.Median;

import java.math.BigDecimal;
import java.util.Arrays;
@JsonPropertyOrder({"runningTime","invocationCount","msPerInvocation","rollingMaxRunningTime","rollingMinRunningTime"})
@Getter
public class StopWatch {

    String id;
    long numberProcessed = 0;
    long lastNumberProcessed = 0;
    long lastRunningTime = 0;
    @JsonIgnore
    long startTime = 0;
    long invocationCount = 0;
    long recurseDepth = 0;
    @JsonIgnore
    long runningTime = 0;
    long maxRecurseDepth = 0;
    boolean running = false;
    @JsonIgnore
    private long firstInvocation = 0;
    @JsonIgnore
    long firstTime = 0;
    @JsonIgnore
    long[] rollingRunningTimes = new long[1000];
    @JsonIgnore
    int rollingRunningTimesIndex = 0;

    public StopWatch(String id) {
        this.id = id;
        Arrays.fill(rollingRunningTimes, -1);
    }
    @JsonProperty()
    public long getRollingAverageRunningTime() {
        Mean mean = new Mean();
        double[] filtered = Arrays.stream(rollingRunningTimes).filter((i) -> i >= 0).mapToDouble(x -> (double) x).toArray();
        return (long) mean.evaluate(filtered);
//        long total = 0;
//        int count=0;
//        for (int i = 0; i < rollingRunningTimes.length; i++) {
//            if (rollingRunningTimes[i] >= 0) {
//                total += rollingRunningTimes[i];
//                count++;
//            }
//        }
//        return (count > 0) ?  total / count : 0;
    }
    @JsonProperty()
    public long getRollingMaxRunningTime() {

        long max = 0;
        for (int i = 0; i < rollingRunningTimes.length; i++) {
            if (rollingRunningTimes[i] >= 0)
                max = Math.max(max, rollingRunningTimes[i]);
        }
        return max;
    }
    @JsonProperty()
    public long getRollingMinRunningTime() {
        long min = Long.MAX_VALUE;
        for (int i = 0; i < rollingRunningTimes.length; i++) {
            if (rollingRunningTimes[i] >= 0)
                min = Math.min(min, rollingRunningTimes[i]);
        }
        return min;
    }
    @JsonProperty()
    public double getRollingStandardDeviationRunningTime() {
        StandardDeviation sd = new StandardDeviation();
        double[] filtered = Arrays.stream(rollingRunningTimes).filter((i) -> i >= 0).mapToDouble(x -> (double) x).toArray();
        return sd.evaluate(filtered);
    }
    @JsonProperty()
    public double getRollingMedian() {
        Median median = new Median();
        double[] filtered = Arrays.stream(rollingRunningTimes).filter((i) -> i >= 0).mapToDouble(x -> (double) x).toArray();
        return median.evaluate(filtered);
    }
    @JsonIgnore
    public long[] getRollingRunningTimes() {
        return rollingRunningTimes;
    }
    @JsonIgnore
    public String getId() {
        return this.id;
    }

    public synchronized void start() {
        if (this.invocationCount == 0) setFirstInvocation(System.currentTimeMillis());
        this.invocationCount++;
        if (recurseDepth == 0) {
            startTime = System.currentTimeMillis();
        }
        if (firstTime == 0) firstTime = startTime;
        recurseDepth++;
        maxRecurseDepth = Math.max(maxRecurseDepth, recurseDepth);
        running = true;
    }

    public synchronized void stop() {
        if (recurseDepth == 1) {
            long time = (System.currentTimeMillis() - startTime);
            lastRunningTime = time;
            rollingRunningTimes[rollingRunningTimesIndex++ % rollingRunningTimes.length] = time;
            runningTime = runningTime + time;
        }
        recurseDepth--;
        running = false;
    }
    @JsonIgnore
    public int getRecurseDepth() {
        return (int) recurseDepth;
    }

    public int getMsPerUnitProcessed() {
        if (numberProcessed != 0) {
            return Math.round(getTotalTimeMillis() / (float) numberProcessed);
        }
        return -1;
    }

    public synchronized long getTotalTimeMillis() {
        if (running) return (System.currentTimeMillis() - startTime);
        else return runningTime;
    }
    @JsonIgnore
    public String toString() {
        try {
            String stats = stats(getTotalTimeMillis(), getNumberProcessed());
            return this.id
                    + " Total: "
                    + DateUtil.msecToHumanReadable(getTotalTimeMillis())
                    + " processing "
                    + this.getNumberProcessed()
                    + " units. that's "
                    + stats;
        } catch (Exception e) {
            return "error";
        }
    }
    @JsonIgnore
    public String getLastInvocationStats() {
        try {
            String stats = stats(getLastRunningTime(), getLastNumberProcessed());
            return this.id
                    + " Last Invocation: "
                    + DateUtil.msecToHumanReadable(getLastRunningTime())
                    + " processing "
                    + getLastNumberProcessed()
                    + " units. that's "
                    + stats;
        } catch (Exception e) {
            return "error";
        }
    }
    @JsonIgnore
    private String stats(long time, long units) {
        try {
            BigDecimal timeDB = new BigDecimal(time);
            timeDB = timeDB.setScale(2, BigDecimal.ROUND_DOWN);
            BigDecimal unitsDB = new BigDecimal(units);
            unitsDB = unitsDB.setScale(2, BigDecimal.ROUND_DOWN);
            return (timeDB.divide(unitsDB, BigDecimal.ROUND_DOWN) + " ms per unit ");
        } catch (Exception e) {
            return e.getClass().getSimpleName();
        }
    }
    @JsonIgnore
    public Long getLastRunningTime() {
        long time = this.lastRunningTime;
        return (time != 0) ? time : 0;
    }
    @JsonIgnore
    private Long getLastNumberProcessed() {
        long number = this.lastNumberProcessed;
        return (number != 0) ? number : 1;
    }
    @JsonIgnore
    public String getTotalInvocationStats() {
        return this.toString();
    }

    public void addToNumberProcessed(int number) {
        this.numberProcessed = this.numberProcessed + number;
        this.lastNumberProcessed = number;
    }

    public void addToNumberProcessed(Long number) {
        this.numberProcessed = this.numberProcessed + number;
        this.lastNumberProcessed = number;
    }
    @JsonIgnore
    public long getNumberProcessed() {
        return this.numberProcessed;
    }

    public void resetWatch() {
        numberProcessed = 0;
        lastNumberProcessed = 0;
        lastRunningTime = 0;
        startTime = 0;
        invocationCount = 0;
        recurseDepth = 0;
        runningTime = 0;
        maxRecurseDepth = 0;
        running = false;
        firstInvocation = 0;
    }
    public void setInvocationCount(long invocationCount) {
        this.invocationCount = invocationCount;
    }

    public void setMaxRecurseDepth(long maxRecurseDepth) {
        this.maxRecurseDepth = maxRecurseDepth;
    }

    public int getMsPerInvocation() {
        if (invocationCount != 0) {
            return Math.round(getTotalTimeMillis() / (float) invocationCount);
        }
        return -1;
    }

    public void setFirstInvocation(long firstInvocation) {
        this.firstInvocation = firstInvocation;
    }

    public synchronized void addToTotalTimeMillis(long totalTimeMillis) {
        this.runningTime += totalTimeMillis;
    }

    public synchronized void addToInvocationCount(long invocationCount) {
        this.invocationCount += invocationCount;
    }


}

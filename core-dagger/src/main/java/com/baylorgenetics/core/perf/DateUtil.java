package com.baylorgenetics.core.perf;

public final class DateUtil {

  public static String msecToHumanReadable(long msecs) {

    StringBuffer sb = new StringBuffer();
    long hours = (msecs / (1000 * 60 * 60));
    long minutes = (msecs % (1000 * 60 * 60)) / (1000 * 60);
    long seconds = ((msecs % (1000 * 60 * 60)) % (1000 * 60)) / 1000;
    long millis = (((msecs % (1000 * 60 * 60)) % (1000 * 60)) % 1000);

    if (hours > 0) {
      sb.append(hours);
      sb.append(" hours. ");
    }
    if (minutes > 0) {
      sb.append(minutes);
      sb.append(" minutes. ");
    }
    if (seconds > 0) {
      sb.append(seconds);
      sb.append(" seconds. ");
    }
    if (millis > 0) {
      sb.append(millis);
      sb.append(" msecs. ");
    }

    return sb.toString();
  }
}

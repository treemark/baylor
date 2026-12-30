package com.baylorgenetics.core.thread;

import javax.inject.Singleton;

@Singleton
public class AggregateStopWatchData {

	// @Inject
	// public AggregateStopWatchData() {
	//
	// }
	//
	// Map<String, List<StackAwareStopWatch>> aggregates = new HashMap<String,
	// List<StackAwareStopWatch>>();
	//
	// long dataExpirationInMsec = 1000 * 60;
	//
	// public void addToAggregate(Collection<? extends StackAwareStopWatch> watches)
	// {
	// for (StackAwareStopWatch watch : watches) {
	// addToAggregate(watch);
	// }
	// }
	//
	// public synchronized void addToAggregate(StackAwareStopWatch watch) {
	// List<StackAwareStopWatch> existingWatchs = aggregates.get(watch.getId());
	// if (existingWatchs == null) {
	// existingWatchs = new LinkedList<StackAwareStopWatch>();
	// aggregates.put(watch.getId(), existingWatchs);
	// }
	// long now = System.currentTimeMillis();
	// existingWatchs.add(existingWatchs.size(), watch);
	// for (Iterator<StackAwareStopWatch> i = existingWatchs.iterator();
	// i.hasNext();) {
	// StackAwareStopWatch sw = i.next();
	// if (now - sw.getStartTime() > dataExpirationInMsec) {
	// i.remove();
	// } else {
	// break;
	// }
	// }
	// }
	//
	// public long getDataExpiration() {
	// return dataExpirationInMsec;
	// }
	//
	// public void setDataExpiration(long dataExpirationInMsec) {
	// this.dataExpirationInMsec = dataExpirationInMsec;
	// }
	//
	// public synchronized List<StackAwareStopWatch> getAggregateWatches() {
	// List<StackAwareStopWatch> aggregates = new ArrayList<StackAwareStopWatch>();
	// for (Map.Entry<String, List<StackAwareStopWatch>> entry :
	// this.aggregates.entrySet()) {
	// StackAwareStopWatch aggregate = new StackAwareStopWatch(entry.getKey());
	// for (StackAwareStopWatch watch : entry.getValue()) {
	// aggregate.addToInvocationCount(watch.getInvocationCount());
	// aggregate.addToNumberProcessed(watch.getNumberProcessed());
	// aggregate.addToTotalTimeMillis(watch.getTotalTimeMillis());
	// aggregate.addToNetworkRetry(watch.getNetworkRetrys());
	// }
	// aggregates.add(aggregate);
	// }
	// return aggregates;
	// }
}

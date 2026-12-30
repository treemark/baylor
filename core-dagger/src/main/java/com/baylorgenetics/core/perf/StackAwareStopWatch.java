package com.baylorgenetics.core.perf;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

public class StackAwareStopWatch {

    static ObjectMapper mapper = new ObjectMapper();

    static Logger logger = LoggerFactory.getLogger(StackAwareStopWatch.class);

    @Getter
    @Setter
    @EqualsAndHashCode
    @AllArgsConstructor
    public static class WatchNodeId {
        Class cls;
        String name;

        public String toString() {
            return cls.getSimpleName() + "." + name;
        }
    }

    @Getter
    @Setter
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"name","sw","children"})
    public static class WatchNode {
        @JsonIgnore
        private String stackInfo;

        public WatchNode(WatchNodeId k, WatchNode parent) {
            this.id = k;
            this.sw = new StopWatch(k.name);
            this.parent = parent;
            stackInfo = Arrays.stream(Thread.currentThread().getStackTrace())
                    .filter(
                            el ->
                                    el.getClassName().startsWith("com.baylorgenetics")
                                            && !el.getClassName().startsWith("com.baylorgenetics.core.perf"))
                    .map(el -> el.toString())
                    .collect(Collectors.joining("\n"));
        }


        public WatchNode(Class cls, String name, WatchNode parent) {
            this(new WatchNodeId(cls, name), parent);
        }
        @JsonIgnore
        UUID uuid = UUID.randomUUID();
        @JsonIgnore
        WatchNodeId id;
        @JsonIgnore
        Map<WatchNodeId, WatchNode> children = new HashMap<>();
        StopWatch sw;
        @JsonIgnore
        WatchNode parent;
        String sql;

        WatchNode getChild(Class cls, String name) {
            return children.computeIfAbsent(new WatchNodeId(cls, name), (k) -> new WatchNode(k, this));
        }

        public void start() {
            sw.start();
        }

        public void stop() {
            sw.stop();
        }

        @JsonProperty
        public String getName() {
            return id.toString();
        }

        @JsonProperty
        public Collection<WatchNode> getChildren() {return children.values();}
        @JsonIgnore
        public String getNameStack() {
            List<WatchNode> stack = new LinkedList<>();
            stack.add(this);
            WatchNode n = this.parent;
            while (n != null && n.getParent() != null) {
                stack.add(0, n);
                n = n.parent;
            }
            return stack.stream().map(wn -> wn.getName()).collect(Collectors.joining(":"));
        }

        public void collectDescendents(List<WatchNode> descendents) {
            descendents.add(this);
            for (WatchNode c : this.children.values())
                c.collectDescendents(descendents);
        }
    }

    static ThreadLocal<Stack<WatchNode>> watchNodeStack = ThreadLocal.withInitial(
            () -> {
                Stack<WatchNode> stack = new Stack<WatchNode>();
                stack.push(new WatchNode(StackAwareStopWatch.class, "root", null));
                return stack;
            }
    );

    public static WatchNode getRootNode() {
        return watchNodeStack.get().firstElement();
    }

    private static WatchNode getPresentNode() {
        return watchNodeStack.get().peek();
    }

    public static List<WatchNode> getAllNodes() {
        List<WatchNode> nodes = new ArrayList<>();
        getRootNode().collectDescendents(nodes);
        return nodes;
    }

    public static WatchNode getWatch(Class cls, String name) {
        if (watchNodeStack.get().size() == 0) {
            watchNodeStack.get().push(new WatchNode(StackAwareStopWatch.class, "root", null));
        }
        WatchNode parent = watchNodeStack.get().peek();
        watchNodeStack.get().push(parent.getChild(cls, name));
        return watchNodeStack.get().peek();
    }

    @SneakyThrows
    public static <T> T timeOperation(Class cls, String name, Callable<T> c) {
        WatchNode sw = getWatch(cls, name);
        try {
            sw.start();
            return c.call();
        } finally {
            sw.stop();
            watchNodeStack.get().pop();
        }
    }

    public static void timeOperation(Class cls, String name, Runnable r, boolean disabled) {
        if (disabled) {
            r.run();
        } else {
            timeOperation(cls, name, r);
        }
    }

        @SneakyThrows
    public static void timeOperation(Class cls, String name, Runnable r) {
        WatchNode sw = getWatch(cls, name);
        try {
            sw.start();
            r.run();
        } finally {
            sw.stop();
            watchNodeStack.get().pop();
        }
    }

    public static void clearWatches() {
//        if (watchNodeStack.get().size() > 1) {
//            Stack<WatchNode> stack = watchNodeStack.get();
//            for (WatchNode node: stack) {
//                logger.error("Watch stack: "+ node.getId());
//            }
//            throw new IllegalStateException("Can't Stop watches while one is running");
//        }
        watchNodeStack.remove();
    }

    public static void addToUnitsProcessed(int amount) {
        if (!watchNodeStack.get().isEmpty() )
            watchNodeStack.get().peek().getSw().addToNumberProcessed(amount);
    }

    public static void addSql(String sql) {
        watchNodeStack.get().peek().setSql(sql);
    }


    @SneakyThrows
    public static String watchesToJson() {
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(StackAwareStopWatch.getRootNode());
    }
}

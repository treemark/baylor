package com.baylor.code.analysis.visualization;

/**
 * A directed relationship between two node ids in a visualization {@link Graph}.
 * {@link Style} carries DOT presentation hints (color, line style, arrow size, width).
 */
public final class GraphEdge {

    private final String fromId;
    private final String toId;
    private final String label;
    private final Style style;

    public GraphEdge(String fromId, String toId, String label, Style style) {
        this.fromId = fromId;
        this.toId = toId;
        this.label = label;
        this.style = style;
    }

    public GraphEdge(String fromId, String toId) {
        this(fromId, toId, null, Style.solid());
    }

    public String getFromId() {
        return fromId;
    }

    public String getToId() {
        return toId;
    }

    public String getLabel() {
        return label;
    }

    public Style getStyle() {
        return style;
    }

    public String getSafeFromId() {
        return "\"" + fromId.replace("\"", "\\\"") + "\"";
    }

    public String getSafeToId() {
        return "\"" + toId.replace("\"", "\\\"") + "\"";
    }

    /** Label safe for a DOT double-quoted string (empty when absent). */
    public String getSafeLabel() {
        return label == null ? "" : label.replace("\"", "\\\"");
    }

    /** DOT presentation attributes for an edge. */
    public static final class Style {

        private final String color;
        private final String lineStyle;
        private final double arrowSize;
        private final int penWidth;

        public Style(String color, String lineStyle, double arrowSize, int penWidth) {
            this.color = color;
            this.lineStyle = lineStyle;
            this.arrowSize = arrowSize;
            this.penWidth = penWidth;
        }

        public String getColor() {
            return color;
        }

        public String getLineStyle() {
            return lineStyle;
        }

        public double getArrowSize() {
            return arrowSize;
        }

        public int getPenWidth() {
            return penWidth;
        }

        public static Style solid() {
            return new Style("#424242", "solid", 0.7, 1);
        }

        public static Style dashed() {
            return new Style("#0097a7", "dashed", 0.7, 1);
        }

        public static Style dotted() {
            return new Style("#757575", "dotted", 0.7, 1);
        }
    }
}

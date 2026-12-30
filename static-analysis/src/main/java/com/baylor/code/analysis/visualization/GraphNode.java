package com.baylor.code.analysis.visualization;

/**
 * A display node in a visualization {@link Graph}.
 *
 * <p>The {@code id} is a stable, unique key used for dedupe and as the DOT node
 * identifier; the {@code label} is what renders. {@link Style} carries DOT
 * presentation hints so callers control look-and-feel without touching the renderer.</p>
 */
public final class GraphNode {

    private final String id;
    private final String label;
    private final Style style;

    public GraphNode(String id, String label, Style style) {
        this.id = id;
        this.label = label;
        this.style = style;
    }

    public GraphNode(String id, String label) {
        this(id, label, Style.box());
    }

    public String getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    public Style getStyle() {
        return style;
    }

    /** DOT-safe quoted id (escapes embedded double quotes). */
    public String getSafeId() {
        return "\"" + id.replace("\"", "\\\"") + "\"";
    }

    /** Label safe for a DOT double-quoted string (escapes embedded quotes; {@code \n} passes through). */
    public String getSafeLabel() {
        return label == null ? "" : label.replace("\"", "\\\"");
    }

    /** DOT presentation attributes for a node. */
    public static final class Style {

        private final String fillColor;
        private final String borderColor;
        private final String shape;
        private final int penWidth;

        public Style(String fillColor, String borderColor, String shape, int penWidth) {
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            this.shape = shape;
            this.penWidth = penWidth;
        }

        public String getFillColor() {
            return fillColor;
        }

        public String getBorderColor() {
            return borderColor;
        }

        public String getShape() {
            return shape;
        }

        public int getPenWidth() {
            return penWidth;
        }

        public static Style box() {
            return new Style("#e1bee7", "#7b1fa2", "box", 1);
        }

        public static Style ellipse() {
            return new Style("#bbdefb", "#1565c0", "ellipse", 1);
        }

        public static Style plain() {
            return new Style("#eeeeee", "#757575", "box", 1);
        }
    }
}

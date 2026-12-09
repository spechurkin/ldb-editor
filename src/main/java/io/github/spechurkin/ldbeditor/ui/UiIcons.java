package io.github.spechurkin.ldbeditor.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * Lightweight vector icons rendered via JavaFX {@link SVGPath} using 24x24 Lucide-style stroke geometry.
 * Stroke color is inherited from CSS ({@code .ui-icon-path}) so icons adapt to dark/light themes and button states.
 */
public final class UiIcons {
    public static final String FOLDER_OPEN =
            "M6 14l1.5-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.54 6a2 2 0 0 1-1.95 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2";
    public static final String FOLDER_PLUS =
            "M12 10v6 M9 13h6 M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z";
    public static final String SAVE =
            "M15.2 3a2 2 0 0 1 1.4.6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z M17 21v-7a1 1 0 0 0-1-1H8a1 1 0 0 0-1 1v7 M7 3v4a1 1 0 0 0 1 1h7";
    public static final String UNDO =
            "M3 7v6h6 M21 17a9 9 0 0 0-9-9 9 9 0 0 0-6 2.3L3 13";
    public static final String REFRESH =
            "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8 M21 3v5h-5 M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16 M8 16H3v5";
    public static final String PLUS =
            "M5 12h14 M12 5v14";
    public static final String TRASH =
            "M3 6h18 M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6 M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2 M10 11v6 M14 11v6";
    public static final String LAYERS =
            "m12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83Z M22 12.65l-9.17 4.16a2 2 0 0 1-1.66 0L2 12.65 M22 17.65l-9.17 4.16a2 2 0 0 1-1.66 0L2 17.65";
    public static final String SEARCH =
            "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z m10 2-4.35-4.35";
    public static final String X_CLOSE =
            "M18 6 6 18 M6 6l12 12";
    public static final String COPY =
            "M8 8h12a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2";
    public static final String CHECK =
            "M20 6 9 17l-5-5";
    public static final String DATABASE =
            "M12 3C7.03 3 3 4.34 3 6s4.03 3 9 3 9-1.34 9-3-4.03-3-9-3z M3 6v12c0 1.66 4.03 3 9 3s9-1.34 9-3V6 M3 12c0 1.66 4.03 3 9 3s9-1.34 9-3";
    public static final String CPU =
            "M6 6h12v12H6z M9 9h6v6H9z M9 2v4 M15 2v4 M9 18v4 M15 18v4 M2 9h4 M2 15h4 M18 9h4 M18 15h4";
    public static final String SUN =
            "M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8z M12 2v2 M12 20v2 M4.93 4.93l1.41 1.41 M17.66 17.66l1.41 1.41 M2 12h2 M20 12h2 M6.34 17.66l-1.41 1.41 M19.07 4.93l-1.41 1.41";
    public static final String MOON =
            "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z";
    public static final String SLIDERS =
            "M21 4h-7 M10 4H3 M21 12h-9 M8 12H3 M21 20h-5 M12 20H3 M14 2v4 M8 10v4 M16 18v4";
    public static final String KEY =
            "M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.78 7.78 5.5 5.5 0 0 1 7.78-7.78zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4";
    public static final String ALERT_TRIANGLE =
            "m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z M12 9v4 M12 17h.01";
    public static final String FILE_CODE =
            "M14.5 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7.5L14.5 2z M14 2v6h6 M10 13l-2 2 2 2 M14 17l2-2-2-2";

    private UiIcons() {
    }

    public static Node create(String svgContent, double size) {
        return create(svgContent, size, 1.85);
    }

    public static Node create(String svgContent, double size, double strokeWidth) {
        SVGPath path = new SVGPath();
        path.setContent(svgContent);
        path.setFill(Color.TRANSPARENT);
        path.setStrokeWidth(strokeWidth);
        path.setStrokeLineCap(StrokeLineCap.ROUND);
        path.setStrokeLineJoin(StrokeLineJoin.ROUND);
        path.getStyleClass().add("ui-icon-path");

        double scale = size / 24.0;
        path.setScaleX(scale);
        path.setScaleY(scale);

        // Wrap in Group so StackPane lays out the scaled visual bounds accurately
        Group wrapper = new Group(path);
        StackPane box = new StackPane(wrapper);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        box.getStyleClass().add("ui-icon");
        return box;
    }

    public static HBox dialogHeader(String svgContent, String title) {
        StackPane iconBadge = new StackPane(create(svgContent, 18, 1.8));
        iconBadge.getStyleClass().add("dialog-header-icon");

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("dialog-header-title");

        HBox header = new HBox(iconBadge, titleLabel);
        header.getStyleClass().add("dialog-header-box");
        return header;
    }
}

package io.github.spechurkin.ldbeditor.ui;

import javafx.css.CssParser;
import javafx.css.Stylesheet;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.Test;

import java.net.URL;

import static org.junit.jupiter.api.Assertions.*;

class StylesheetAndThemeTest {

    @Test
    void stylesheetParsesWithoutCssErrors() throws Exception {
        URL cssUrl = LdbEditorApp.class.getResource("/io/github/spechurkin/ldbeditor/styles.css");
        assertNotNull(cssUrl, "styles.css resource must exist");

        CssParser.errorsProperty().clear();
        Stylesheet sheet = new CssParser().parse(cssUrl);
        assertNotNull(sheet);
        assertFalse(sheet.getRules().isEmpty(), "Parsed stylesheet should contain rules");
        assertTrue(
                CssParser.errorsProperty().isEmpty(),
                () -> "Unexpected CSS parse errors: " + CssParser.errorsProperty()
        );
    }

    @Test
    void themeClassTogglesCleanlyOnRoot() {
        LdbEditorApp.Theme original = LdbEditorApp.getTheme();
        try {
            VBox root = new VBox();

            LdbEditorApp.setTheme(LdbEditorApp.Theme.LIGHT);
            LdbEditorApp.applyThemeClass(root);
            LdbEditorApp.applyThemeClass(root);
            assertEquals(1, root.getStyleClass().stream().filter("theme-light"::equals).count());

            LdbEditorApp.setTheme(LdbEditorApp.Theme.DARK);
            LdbEditorApp.applyThemeClass(root);
            assertFalse(root.getStyleClass().contains("theme-light"));
        } finally {
            LdbEditorApp.setTheme(original);
        }
    }

    @Test
    void vectorIconsCreateSizedNodes() {
        var icon = UiIcons.create(UiIcons.DATABASE, 16);
        assertNotNull(icon);
        assertTrue(icon.getStyleClass().contains("ui-icon"));
    }
}

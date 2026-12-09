package io.github.spechurkin.ldbeditor.ui;

import io.github.spechurkin.ldbeditor.core.NativeLibraryManager;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.stage.Stage;

import java.net.URL;
import java.util.prefs.Preferences;

/**
 * JavaFX application bootstrap and centralized theme management for LDB Editor.
 */
public final class LdbEditorApp extends Application {
    public enum Theme {
        DARK,
        LIGHT
    }

    private static final String STYLESHEET = "/io/github/spechurkin/ldbeditor/styles.css";
    private static final String LIGHT_CLASS = "theme-light";
    private static final String PREF_THEME = "ui.theme";
    private static final Preferences PREFS = Preferences.userNodeForPackage(LdbEditorApp.class);

    private static volatile Theme currentTheme = loadSavedTheme();

    private MainWindow mainWindow;

    public static Theme getTheme() {
        return currentTheme;
    }

    public static void setTheme(Theme theme) {
        Theme resolved = theme == null ? Theme.DARK : theme;
        currentTheme = resolved;
        PREFS.put(PREF_THEME, resolved.name());
    }

    public static void applyTheme(Scene scene) {
        if (scene == null) {
            return;
        }
        URL css = LdbEditorApp.class.getResource(STYLESHEET);
        if (css != null) {
            String uri = css.toExternalForm();
            if (!scene.getStylesheets().contains(uri)) {
                scene.getStylesheets().add(uri);
            }
        }
        applyThemeClass(scene.getRoot());
    }

    public static void applyTheme(DialogPane pane) {
        if (pane == null) {
            return;
        }
        URL css = LdbEditorApp.class.getResource(STYLESHEET);
        if (css != null) {
            String uri = css.toExternalForm();
            if (!pane.getStylesheets().contains(uri)) {
                pane.getStylesheets().add(uri);
            }
        }
        applyThemeClass(pane);
    }

    public static void applyThemeClass(Parent root) {
        if (root == null) {
            return;
        }
        if (currentTheme == Theme.LIGHT) {
            if (!root.getStyleClass().contains(LIGHT_CLASS)) {
                root.getStyleClass().add(LIGHT_CLASS);
            }
        } else {
            root.getStyleClass().remove(LIGHT_CLASS);
        }
    }

    private static Theme loadSavedTheme() {
        String saved = PREFS.get(PREF_THEME, Theme.DARK.name());
        return "LIGHT".equalsIgnoreCase(saved) ? Theme.LIGHT : Theme.DARK;
    }

    @Override
    public void start(Stage primaryStage) {
        NativeLibraryManager.applySavedPreferenceIfUnset();
        mainWindow = new MainWindow(primaryStage);
        mainWindow.show();
    }

    @Override
    public void stop() {
        if (mainWindow != null) {
            mainWindow.shutdown();
        }
    }
}

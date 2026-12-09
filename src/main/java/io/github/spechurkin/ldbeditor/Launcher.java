package io.github.spechurkin.ldbeditor;

import io.github.spechurkin.ldbeditor.core.NativeLibraryManager;
import io.github.spechurkin.ldbeditor.ui.LdbEditorApp;
import javafx.application.Application;

/**
 * Non-Application entry point so JavaFX launches cleanly from the classpath without module-path flags.
 */
public final class Launcher {
    private Launcher() {
    }

    static void main(String[] args) {
        NativeLibraryManager.applySavedPreferenceIfUnset();
        Application.launch(LdbEditorApp.class, args);
    }
}

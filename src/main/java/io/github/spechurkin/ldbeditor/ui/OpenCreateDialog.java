package io.github.spechurkin.ldbeditor.ui;

import io.github.spechurkin.ldbeditor.i18n.I18n;
import io.multileveldb.options.Compression;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Modality;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Dialog for opening an existing LevelDB directory or creating a new one with engine options.
 */
public final class OpenCreateDialog {
    private OpenCreateDialog() {
    }

    public static Optional<Result> show(Window owner, boolean createMode, Path initialDir) {
        Dialog<Result> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        String title = I18n.t(createMode ? "dialog.create.title" : "dialog.open.title");
        dialog.setTitle(title);
        dialog.setResizable(true);
        LdbEditorApp.applyTheme(dialog.getDialogPane());
        dialog.getDialogPane().setHeader(UiIcons.dialogHeader(
                createMode ? UiIcons.FOLDER_PLUS : UiIcons.FOLDER_OPEN, title
        ));

        ButtonType okType = new ButtonType(I18n.t("dialog.ok"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType(I18n.t("dialog.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(okType, cancelType);

        TextField pathField = new TextField();
        pathField.setPromptText(I18n.t("dialog.open.path.prompt"));
        pathField.getStyleClass().add("mono");
        if (initialDir != null) {
            pathField.setText(initialDir.toString());
        }
        HBox.setHgrow(pathField, Priority.ALWAYS);

        Button browseBtn = new Button(I18n.t("dialog.browse"), UiIcons.create(UiIcons.FOLDER_OPEN, 14));
        browseBtn.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle(I18n.t(createMode ? "dialog.create.title" : "dialog.open.title"));
            Path candidate = tryParentOrDir(pathField.getText().trim(), initialDir);
            if (candidate != null && Files.isDirectory(candidate)) {
                chooser.setInitialDirectory(candidate.toFile());
            }
            File dir = chooser.showDialog(dialog.getDialogPane().getScene().getWindow());
            if (dir != null) {
                pathField.setText(dir.getAbsolutePath());
            }
        });

        HBox pathBox = new HBox(8, pathField, browseBtn);
        pathBox.setAlignment(Pos.CENTER_LEFT);

        ComboBox<Compression> compressionBox = new ComboBox<>();
        compressionBox.getItems().addAll(Compression.SNAPPY, Compression.NONE);
        compressionBox.setValue(Compression.SNAPPY);

        CheckBox createIfMissingBox = new CheckBox(I18n.t("dialog.open.create_if_missing"));
        createIfMissingBox.setSelected(false);

        Label errorLabel = new Label();
        errorLabel.getStyleClass().add("error-label");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Label pathLabel = new Label(I18n.t("dialog.open.path"));
        pathLabel.getStyleClass().add("field-label");
        Label compLabel = new Label(I18n.t("dialog.open.compression"));
        compLabel.getStyleClass().add("field-label");

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.add(pathLabel, 0, 0);
        grid.add(pathBox, 1, 0);
        GridPane.setHgrow(pathBox, Priority.ALWAYS);

        grid.add(compLabel, 0, 1);
        grid.add(compressionBox, 1, 1);

        if (!createMode) {
            grid.add(createIfMissingBox, 1, 2);
        }

        VBox content = new VBox(12, grid, errorLabel);
        content.setPrefWidth(560);
        dialog.getDialogPane().setContent(content);

        Button okButton = (Button) dialog.getDialogPane().lookupButton(okType);
        okButton.getStyleClass().add("primary-button");
        okButton.addEventFilter(ActionEvent.ACTION, event -> {
            errorLabel.setText("");
            errorLabel.setVisible(false);
            errorLabel.setManaged(false);
            String raw = pathField.getText().trim();
            if (raw.isEmpty()) {
                showError(errorLabel, I18n.t("dialog.open.error.empty_path"));
                event.consume();
                return;
            }
            Path target;
            try {
                target = Path.of(raw).toAbsolutePath().normalize();
            } catch (Exception ex) {
                showError(errorLabel, ex.getMessage());
                event.consume();
                return;
            }
            if (createMode) {
                Path parent = target.getParent();
                if (parent != null && !Files.exists(parent)) {
                    showError(errorLabel, I18n.t("dialog.create.error.parent_missing", parent));
                    event.consume();
                    return;
                }
                if (Files.isDirectory(target) && !isDirectoryEmpty(target)) {
                    showError(errorLabel, I18n.t("dialog.create.error.exists", target));
                    event.consume();
                }
            }
        });

        dialog.setResultConverter(btn -> {
            if (btn == okType) {
                Path target = Path.of(pathField.getText().trim()).toAbsolutePath().normalize();
                return new Result(target, compressionBox.getValue(), createMode || createIfMissingBox.isSelected());
            }
            return null;
        });

        return dialog.showAndWait();
    }

    private static void showError(Label label, String text) {
        label.setText(text);
        label.setVisible(true);
        label.setManaged(true);
    }

    private static Path tryParentOrDir(String raw, Path fallback) {
        if (!raw.isEmpty()) {
            try {
                Path p = Path.of(raw);
                if (Files.isDirectory(p)) return p;
                if (p.getParent() != null && Files.isDirectory(p.getParent())) return p.getParent();
            } catch (Exception ignored) {
                // fall through
            }
        }
        return fallback;
    }

    private static boolean isDirectoryEmpty(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.findAny().isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    public record Result(Path path, Compression compression, boolean createIfMissing) {
    }
}

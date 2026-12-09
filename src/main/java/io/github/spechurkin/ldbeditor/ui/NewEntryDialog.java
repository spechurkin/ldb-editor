package io.github.spechurkin.ldbeditor.ui;

import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.ByteArrayKey;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;
import io.github.spechurkin.ldbeditor.i18n.I18n;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;

import java.util.Optional;

/**
 * Dialog for creating a new binary-safe LevelDB entry (UTF-8 or Hex for both key and value).
 */
public final class NewEntryDialog {
    private NewEntryDialog() {
    }

    public static Optional<Result> show(Window owner, WorkspaceModel workspace, byte[] initialKey, byte[] initialValue) {
        Dialog<Result> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        String title = I18n.t("dialog.new_entry.title");
        dialog.setTitle(title);
        dialog.setResizable(true);
        LdbEditorApp.applyTheme(dialog.getDialogPane());
        dialog.getDialogPane().setHeader(UiIcons.dialogHeader(UiIcons.PLUS, title));

        ButtonType addType = new ButtonType(I18n.t("dialog.new_entry.add"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType(I18n.t("dialog.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(addType, cancelType);

        ToggleGroup keyGroup = new ToggleGroup();
        ToggleButton keyUtf8 = new ToggleButton(I18n.t("inspector.mode.utf8"));
        ToggleButton keyHex = new ToggleButton(I18n.t("inspector.mode.hex"));
        keyUtf8.getStyleClass().add("segmented-toggle");
        keyHex.getStyleClass().add("segmented-toggle");
        keyUtf8.setToggleGroup(keyGroup);
        keyHex.setToggleGroup(keyGroup);
        HBox keySegment = new HBox(keyUtf8, keyHex);
        keySegment.getStyleClass().add("segmented-group");

        boolean keyStartsHex = initialKey != null && !BinaryCodec.isLikelyUtf8Text(initialKey);
        (keyStartsHex ? keyHex : keyUtf8).setSelected(true);
        keyGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null) oldVal.setSelected(true);
        });

        TextField keyField = new TextField();
        keyField.getStyleClass().add("mono");
        if (initialKey != null) {
            keyField.setText(keyStartsHex ? BinaryCodec.toHex(initialKey) : BinaryCodec.decodeUtf8Lossy(initialKey));
        }

        ToggleGroup valGroup = new ToggleGroup();
        ToggleButton valUtf8 = new ToggleButton(I18n.t("inspector.mode.utf8"));
        ToggleButton valHex = new ToggleButton(I18n.t("inspector.mode.hex"));
        valUtf8.getStyleClass().add("segmented-toggle");
        valHex.getStyleClass().add("segmented-toggle");
        valUtf8.setToggleGroup(valGroup);
        valHex.setToggleGroup(valGroup);
        HBox valSegment = new HBox(valUtf8, valHex);
        valSegment.getStyleClass().add("segmented-group");

        boolean valStartsHex = initialValue != null && !BinaryCodec.isLikelyUtf8Text(initialValue);
        (valStartsHex ? valHex : valUtf8).setSelected(true);
        valGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null) oldVal.setSelected(true);
        });

        TextArea valueArea = new TextArea();
        valueArea.getStyleClass().add("mono");
        valueArea.setPrefRowCount(8);
        VBox.setVgrow(valueArea, Priority.ALWAYS);
        if (initialValue != null) {
            valueArea.setText(valStartsHex ? BinaryCodec.toHex(initialValue) : BinaryCodec.decodeUtf8Lossy(initialValue));
        }

        Label errorLabel = new Label();
        errorLabel.getStyleClass().add("error-label");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Label keyLabel = new Label(I18n.t("inspector.key"));
        keyLabel.getStyleClass().add("field-label");
        Region keySpacer = new Region();
        HBox.setHgrow(keySpacer, Priority.ALWAYS);
        HBox keyHeader = new HBox(8, keyLabel, keySpacer, keySegment);
        keyHeader.setAlignment(Pos.CENTER_LEFT);

        Label valLabel = new Label(I18n.t("inspector.value"));
        valLabel.getStyleClass().add("field-label");
        Region valSpacer = new Region();
        HBox.setHgrow(valSpacer, Priority.ALWAYS);
        HBox valHeader = new HBox(8, valLabel, valSpacer, valSegment);
        valHeader.setAlignment(Pos.CENTER_LEFT);

        VBox keySection = new VBox(6, keyHeader, keyField);
        VBox valSection = new VBox(6, valHeader, valueArea);
        VBox.setVgrow(valSection, Priority.ALWAYS);

        VBox content = new VBox(12, keySection, valSection, errorLabel);
        content.setPrefSize(580, 400);
        dialog.getDialogPane().setContent(content);

        final Result[] parsed = new Result[1];
        Button addButton = (Button) dialog.getDialogPane().lookupButton(addType);
        addButton.getStyleClass().add("primary-button");
        addButton.setGraphic(UiIcons.create(UiIcons.PLUS, 14));
        addButton.addEventFilter(ActionEvent.ACTION, event -> {
            errorLabel.setText("");
            errorLabel.setVisible(false);
            errorLabel.setManaged(false);
            try {
                byte[] keyBytes = keyHex.isSelected()
                        ? BinaryCodec.fromHex(keyField.getText())
                        : BinaryCodec.encodeUtf8(keyField.getText());
                byte[] valBytes = valHex.isSelected()
                        ? BinaryCodec.fromHex(valueArea.getText())
                        : BinaryCodec.encodeUtf8(valueArea.getText());
                ByteArrayKey key = ByteArrayKey.of(keyBytes);
                if (workspace.containsActiveKey(key)) {
                    errorLabel.setText(I18n.t("dialog.new_entry.error.duplicate"));
                    errorLabel.setVisible(true);
                    errorLabel.setManaged(true);
                    event.consume();
                    return;
                }
                parsed[0] = new Result(key, valBytes);
            } catch (IllegalArgumentException ex) {
                errorLabel.setText(I18n.t("inspector.error.invalid_hex", ex.getMessage()));
                errorLabel.setVisible(true);
                errorLabel.setManaged(true);
                event.consume();
            }
        });

        dialog.setResultConverter(btn -> btn == addType ? parsed[0] : null);
        return dialog.showAndWait();
    }

    public record Result(ByteArrayKey key, byte[] value) {
    }
}

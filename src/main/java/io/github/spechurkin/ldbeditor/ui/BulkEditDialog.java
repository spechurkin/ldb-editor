package io.github.spechurkin.ldbeditor.ui;

import io.github.spechurkin.ldbeditor.bulk.BulkEditPlanner;
import io.github.spechurkin.ldbeditor.bulk.BulkEditSpec;
import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;
import io.github.spechurkin.ldbeditor.i18n.I18n;
import io.github.spechurkin.ldbeditor.search.SearchQuery;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.util.List;
import java.util.Optional;

/**
 * Interactive bulk-edit dialog with live dry-run preview, collision detection, and stage/direct-write actions.
 */
public final class BulkEditDialog {
    public record Outcome(BulkEditPlanner.Plan plan, boolean writeImmediately) {
    }

    private BulkEditDialog() {
    }

    public static Optional<Outcome> show(
            Window owner,
            WorkspaceModel workspace,
            List<WorkspaceModel.EntryView> filteredEntries,
            List<WorkspaceModel.EntryView> selectedEntries,
            SearchQuery currentFilter
    ) {
        Dialog<Outcome> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        String title = I18n.t("dialog.bulk.title");
        dialog.setTitle(title);
        dialog.setResizable(true);
        LdbEditorApp.applyTheme(dialog.getDialogPane());
        dialog.getDialogPane().setHeader(UiIcons.dialogHeader(UiIcons.LAYERS, title));

        ButtonType stageType = new ButtonType(I18n.t("dialog.bulk.stage"), ButtonBar.ButtonData.OK_DONE);
        ButtonType writeType = new ButtonType(I18n.t("dialog.bulk.apply_write"), ButtonBar.ButtonData.APPLY);
        ButtonType cancelType = new ButtonType(I18n.t("dialog.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(stageType, writeType, cancelType);

        List<WorkspaceModel.EntryView> activeFiltered = filteredEntries.stream()
                .filter(e -> e.status() != WorkspaceModel.EntryStatus.DELETED)
                .toList();
        List<WorkspaceModel.EntryView> activeSelected = selectedEntries.stream()
                .filter(e -> e.status() != WorkspaceModel.EntryStatus.DELETED)
                .toList();

        ToggleGroup scopeGroup = new ToggleGroup();
        RadioButton filteredRadio = new RadioButton(I18n.t("dialog.bulk.scope.filtered", activeFiltered.size()));
        RadioButton selectedRadio = new RadioButton(I18n.t("dialog.bulk.scope.selected", activeSelected.size()));
        filteredRadio.setToggleGroup(scopeGroup);
        selectedRadio.setToggleGroup(scopeGroup);
        filteredRadio.setSelected(true);
        selectedRadio.setDisable(activeSelected.isEmpty());
        HBox scopeRow = new HBox(16, filteredRadio, selectedRadio);
        scopeRow.setAlignment(Pos.CENTER_LEFT);

        ComboBox<BulkEditSpec.Operation> opCombo = new ComboBox<>();
        opCombo.getItems().addAll(BulkEditSpec.Operation.values());
        opCombo.setValue(BulkEditSpec.Operation.REPLACE_IN_VALUE);
        opCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(BulkEditSpec.Operation op) {
                return op == null ? "" : operationLabel(op);
            }

            @Override
            public BulkEditSpec.Operation fromString(String s) {
                return null;
            }
        });
        opCombo.setMaxWidth(Double.MAX_VALUE);

        Label findLabel = new Label(I18n.t("dialog.bulk.find"));
        findLabel.getStyleClass().add("field-label");
        TextField findField = new TextField();
        findField.setPromptText(I18n.t("dialog.bulk.find.prompt"));
        findField.getStyleClass().add("mono");
        if (currentFilter != null && !currentFilter.isEmpty() && currentFilter.mode() != SearchQuery.Mode.HEX) {
            findField.setText(currentFilter.query());
        }

        CheckBox regexBox = new CheckBox(I18n.t("dialog.bulk.use_regex"));
        CheckBox caseBox = new CheckBox(I18n.t("dialog.bulk.case_sensitive"));
        CheckBox dotAllBox = new CheckBox(I18n.t("dialog.bulk.dotall"));
        if (currentFilter != null) {
            regexBox.setSelected(currentFilter.mode() == SearchQuery.Mode.REGEX);
            caseBox.setSelected(currentFilter.caseSensitive());
            dotAllBox.setSelected(currentFilter.regexDotAll());
        }
        dotAllBox.disableProperty().bind(regexBox.selectedProperty().not());
        HBox regexOptionsRow = new HBox(14, regexBox, caseBox, dotAllBox);

        Label replaceLabel = new Label(I18n.t("dialog.bulk.replacement"));
        replaceLabel.getStyleClass().add("field-label");
        TextField replaceField = new TextField();
        replaceField.getStyleClass().add("mono");

        TextArea valueArea = new TextArea();
        valueArea.getStyleClass().add("mono");
        valueArea.setPrefRowCount(3);
        CheckBox hexBox = new CheckBox(I18n.t("dialog.bulk.hex_input"));

        Label scopeLabel = new Label(I18n.t("dialog.bulk.scope"));
        scopeLabel.getStyleClass().add("field-label");
        Label opLabel = new Label(I18n.t("dialog.bulk.operation"));
        opLabel.getStyleClass().add("field-label");

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.add(scopeLabel, 0, 0);
        form.add(scopeRow, 1, 0);
        form.add(opLabel, 0, 1);
        form.add(opCombo, 1, 1);
        form.add(findLabel, 0, 2);
        form.add(findField, 1, 2);
        form.add(regexOptionsRow, 1, 3);
        form.add(replaceLabel, 0, 4);
        form.add(replaceField, 1, 4);
        form.add(valueArea, 1, 5);
        form.add(hexBox, 1, 6);
        GridPane.setHgrow(scopeRow, Priority.ALWAYS);
        GridPane.setHgrow(opCombo, Priority.ALWAYS);
        GridPane.setHgrow(findField, Priority.ALWAYS);
        GridPane.setHgrow(replaceField, Priority.ALWAYS);
        GridPane.setHgrow(valueArea, Priority.ALWAYS);

        Label errorLabel = new Label();
        errorLabel.getStyleClass().add("error-label");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Label summaryLabel = new Label();
        summaryLabel.getStyleClass().add("summary-strip");
        summaryLabel.setMaxWidth(Double.MAX_VALUE);

        ObservableList<BulkEditPlanner.PlannedChange> previewItems = FXCollections.observableArrayList();
        TableView<BulkEditPlanner.PlannedChange> previewTable = buildPreviewTable(previewItems);
        VBox.setVgrow(previewTable, Priority.ALWAYS);

        Button stageButton = (Button) dialog.getDialogPane().lookupButton(stageType);
        stageButton.getStyleClass().add("primary-button");
        Button writeButton = (Button) dialog.getDialogPane().lookupButton(writeType);
        writeButton.getStyleClass().add("accent-save-button");
        writeButton.setGraphic(UiIcons.create(UiIcons.SAVE, 14));

        final BulkEditPlanner.Plan[] currentPlan = new BulkEditPlanner.Plan[1];

        Runnable updateVisibility = () -> {
            BulkEditSpec.Operation op = opCombo.getValue();
            boolean isReplace = op == BulkEditSpec.Operation.REPLACE_IN_VALUE
                    || op == BulkEditSpec.Operation.REPLACE_IN_KEY;
            boolean isSetValue = op == BulkEditSpec.Operation.SET_VALUE;
            boolean isDelete = op == BulkEditSpec.Operation.DELETE_ENTRIES;
            boolean isAffix = op == BulkEditSpec.Operation.PREFIX_VALUE
                    || op == BulkEditSpec.Operation.SUFFIX_VALUE
                    || op == BulkEditSpec.Operation.PREFIX_KEY
                    || op == BulkEditSpec.Operation.SUFFIX_KEY;

            setManagedVisible(findLabel, isReplace);
            setManagedVisible(findField, isReplace);
            setManagedVisible(regexOptionsRow, isReplace);

            setManagedVisible(replaceLabel, !isDelete);
            setManagedVisible(replaceField, isReplace || isAffix);
            setManagedVisible(valueArea, isSetValue);
            setManagedVisible(hexBox, isSetValue);

            if (isReplace) {
                replaceLabel.setText(I18n.t("dialog.bulk.replacement"));
            } else if (isSetValue) {
                replaceLabel.setText(I18n.t("dialog.bulk.value"));
            } else if (op == BulkEditSpec.Operation.PREFIX_VALUE || op == BulkEditSpec.Operation.PREFIX_KEY) {
                replaceLabel.setText(I18n.t("dialog.bulk.prefix"));
            } else if (op == BulkEditSpec.Operation.SUFFIX_VALUE || op == BulkEditSpec.Operation.SUFFIX_KEY) {
                replaceLabel.setText(I18n.t("dialog.bulk.suffix"));
            }
        };

        Runnable refreshPreview = () -> {
            errorLabel.setText("");
            setManagedVisible(errorLabel, false);
            findField.getStyleClass().remove("invalid-input");
            replaceField.getStyleClass().remove("invalid-input");
            valueArea.getStyleClass().remove("invalid-input");

            BulkEditSpec.Operation op = opCombo.getValue();
            List<WorkspaceModel.EntryView> targets = selectedRadio.isSelected() ? activeSelected : activeFiltered;
            String replacementValue = op == BulkEditSpec.Operation.SET_VALUE
                    ? valueArea.getText()
                    : replaceField.getText();
            BulkEditSpec spec = new BulkEditSpec(
                    op,
                    findField.getText(),
                    replacementValue,
                    regexBox.isSelected(),
                    caseBox.isSelected(),
                    dotAllBox.isSelected(),
                    hexBox.isSelected()
            );

            try {
                BulkEditPlanner.Plan plan = BulkEditPlanner.plan(workspace, targets, spec);
                currentPlan[0] = plan;
                previewItems.setAll(plan.changes());
                summaryLabel.setText(I18n.t(
                        "dialog.bulk.summary",
                        plan.modifiedCount(),
                        plan.renamedCount(),
                        plan.deletedCount(),
                        plan.unchangedCount(),
                        plan.skippedBinaryCount(),
                        plan.collisionCount()
                ));
                setManagedVisible(summaryLabel, true);
                if (plan.hasCollisions()) {
                    errorLabel.setText(I18n.t("dialog.bulk.error.collisions", plan.collisionCount()));
                    setManagedVisible(errorLabel, true);
                }
                boolean canApply = !plan.hasCollisions() && plan.actionableCount() > 0;
                stageButton.setDisable(!canApply);
                writeButton.setDisable(!canApply);
            } catch (BulkEditPlanner.InvalidBulkSpecException ex) {
                currentPlan[0] = null;
                previewItems.clear();
                summaryLabel.setText("");
                setManagedVisible(summaryLabel, false);
                errorLabel.setText(ex.getMessage());
                setManagedVisible(errorLabel, true);
                if (op == BulkEditSpec.Operation.SET_VALUE) {
                    valueArea.getStyleClass().add("invalid-input");
                } else {
                    findField.getStyleClass().add("invalid-input");
                }
                stageButton.setDisable(true);
                writeButton.setDisable(true);
            }
        };

        opCombo.valueProperty().addListener((obs, o, n) -> {
            updateVisibility.run();
            refreshPreview.run();
        });
        scopeGroup.selectedToggleProperty().addListener((obs, o, n) -> refreshPreview.run());
        findField.textProperty().addListener((obs, o, n) -> refreshPreview.run());
        replaceField.textProperty().addListener((obs, o, n) -> refreshPreview.run());
        valueArea.textProperty().addListener((obs, o, n) -> refreshPreview.run());
        regexBox.selectedProperty().addListener((obs, o, n) -> refreshPreview.run());
        caseBox.selectedProperty().addListener((obs, o, n) -> refreshPreview.run());
        dotAllBox.selectedProperty().addListener((obs, o, n) -> refreshPreview.run());
        hexBox.selectedProperty().addListener((obs, o, n) -> refreshPreview.run());

        updateVisibility.run();
        refreshPreview.run();

        VBox content = new VBox(12, form, errorLabel, summaryLabel, previewTable);
        content.setPrefSize(880, 590);
        dialog.getDialogPane().setContent(content);

        writeButton.addEventFilter(ActionEvent.ACTION, event -> {
            BulkEditPlanner.Plan plan = currentPlan[0];
            if (plan == null || plan.hasCollisions() || plan.actionableCount() == 0) {
                event.consume();
                return;
            }
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.initOwner(dialog.getDialogPane().getScene().getWindow());
            confirm.setTitle(I18n.t("dialog.bulk.confirm_write.title"));
            confirm.setHeaderText(I18n.t("dialog.bulk.confirm_write.header", plan.actionableCount()));
            confirm.setContentText(I18n.t("dialog.bulk.confirm_write.content", plan.actionableCount(), plan.deletedCount()));
            LdbEditorApp.applyTheme(confirm.getDialogPane());
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
                event.consume();
            }
        });

        dialog.setResultConverter(btn -> {
            BulkEditPlanner.Plan plan = currentPlan[0];
            if (plan == null) return null;
            if (btn == stageType) {
                return new Outcome(plan, false);
            }
            if (btn == writeType) {
                return new Outcome(plan, true);
            }
            return null;
        });

        return dialog.showAndWait();
    }

    private static TableView<BulkEditPlanner.PlannedChange> buildPreviewTable(
            ObservableList<BulkEditPlanner.PlannedChange> items
    ) {
        TableView<BulkEditPlanner.PlannedChange> table = new TableView<>(items);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<BulkEditPlanner.PlannedChange, BulkEditPlanner.ChangeKind> kindCol =
                new TableColumn<>(I18n.t("dialog.bulk.preview.col.kind"));
        kindCol.setPrefWidth(134);
        kindCol.setMaxWidth(165);
        kindCol.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().kind()));
        kindCol.setCellFactory(col -> new TableCell<>() {
            private final Label chip = new Label();

            @Override
            protected void updateItem(BulkEditPlanner.ChangeKind kind, boolean empty) {
                super.updateItem(kind, empty);
                if (empty || kind == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                chip.setText(kindLabel(kind));
                chip.getStyleClass().setAll("status-chip");
                switch (kind) {
                    case UPDATE_VALUE, RENAME_KEY -> chip.getStyleClass().add("status-chip-modified");
                    case DELETE -> chip.getStyleClass().add("status-chip-deleted");
                    case COLLISION -> chip.getStyleClass().add("status-chip-collision");
                    case UNCHANGED, SKIPPED_BINARY -> chip.getStyleClass().add("status-chip-neutral");
                }
                setText(null);
                setGraphic(chip);
            }
        });

        TableColumn<BulkEditPlanner.PlannedChange, String> oldKeyCol = new TableColumn<>(I18n.t("dialog.bulk.preview.col.old_key"));
        oldKeyCol.setCellValueFactory(c -> new SimpleStringProperty(BinaryCodec.preview(c.getValue().oldKey().bytes(), 80)));
        oldKeyCol.getStyleClass().add("mono");

        TableColumn<BulkEditPlanner.PlannedChange, String> newKeyCol = new TableColumn<>(I18n.t("dialog.bulk.preview.col.new_key"));
        newKeyCol.setCellValueFactory(c -> {
            var nk = c.getValue().newKey();
            return new SimpleStringProperty(nk == null ? "—" : BinaryCodec.preview(nk.bytes(), 80));
        });
        newKeyCol.getStyleClass().add("mono");

        TableColumn<BulkEditPlanner.PlannedChange, String> oldValCol = new TableColumn<>(I18n.t("dialog.bulk.preview.col.old_val"));
        oldValCol.setCellValueFactory(c -> {
            byte[] ov = c.getValue().oldValue();
            return new SimpleStringProperty(ov == null ? "—" : BinaryCodec.preview(ov, 80));
        });
        oldValCol.getStyleClass().add("mono");

        TableColumn<BulkEditPlanner.PlannedChange, String> newValCol = new TableColumn<>(I18n.t("dialog.bulk.preview.col.new_val"));
        newValCol.setCellValueFactory(c -> {
            byte[] nv = c.getValue().newValue();
            return new SimpleStringProperty(nv == null ? "—" : BinaryCodec.preview(nv, 80));
        });
        newValCol.getStyleClass().add("mono");

        table.getColumns().addAll(List.of(kindCol, oldKeyCol, newKeyCol, oldValCol, newValCol));
        table.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(BulkEditPlanner.PlannedChange item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("row-modified", "row-deleted", "row-collision");
                if (empty || item == null) return;
                switch (item.kind()) {
                    case UPDATE_VALUE, RENAME_KEY -> getStyleClass().add("row-modified");
                    case DELETE -> getStyleClass().add("row-deleted");
                    case COLLISION -> getStyleClass().add("row-collision");
                    default -> {
                    }
                }
            }
        });
        return table;
    }

    private static void setManagedVisible(javafx.scene.Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static String operationLabel(BulkEditSpec.Operation op) {
        return switch (op) {
            case REPLACE_IN_VALUE -> I18n.t("dialog.bulk.op.replace_value");
            case SET_VALUE -> I18n.t("dialog.bulk.op.set_value");
            case PREFIX_VALUE -> I18n.t("dialog.bulk.op.prefix_value");
            case SUFFIX_VALUE -> I18n.t("dialog.bulk.op.suffix_value");
            case REPLACE_IN_KEY -> I18n.t("dialog.bulk.op.replace_key");
            case PREFIX_KEY -> I18n.t("dialog.bulk.op.prefix_key");
            case SUFFIX_KEY -> I18n.t("dialog.bulk.op.suffix_key");
            case DELETE_ENTRIES -> I18n.t("dialog.bulk.op.delete");
        };
    }

    private static String kindLabel(BulkEditPlanner.ChangeKind kind) {
        return switch (kind) {
            case UPDATE_VALUE -> I18n.t("dialog.bulk.kind.update");
            case RENAME_KEY -> I18n.t("dialog.bulk.kind.rename");
            case DELETE -> I18n.t("dialog.bulk.kind.delete");
            case UNCHANGED -> I18n.t("dialog.bulk.kind.unchanged");
            case SKIPPED_BINARY -> I18n.t("dialog.bulk.kind.binary");
            case COLLISION -> I18n.t("dialog.bulk.kind.collision");
        };
    }
}

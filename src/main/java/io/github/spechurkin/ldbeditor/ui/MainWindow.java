package io.github.spechurkin.ldbeditor.ui;

import io.github.spechurkin.ldbeditor.bulk.BulkEditPlanner;
import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.ByteArrayKey;
import io.github.spechurkin.ldbeditor.core.DbEntry;
import io.github.spechurkin.ldbeditor.core.DbSession;
import io.github.spechurkin.ldbeditor.core.MultiLevelDbSession;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;
import io.github.spechurkin.ldbeditor.i18n.I18n;
import io.github.spechurkin.ldbeditor.search.EntryMatcher;
import io.github.spechurkin.ldbeditor.search.SearchQuery;
import io.multileveldb.errors.CorruptionException;
import io.multileveldb.errors.DbException;
import io.multileveldb.errors.IoException;
import io.multileveldb.errors.LockedException;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Separator;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Main JavaFX window coordinating LevelDB sessions, search/Regex filtering,
 * single-entry inspection/editing, and bulk-edit workflows.
 */
public final class MainWindow {
    private final Stage stage;
    private final WorkspaceModel workspace = new WorkspaceModel();
    private final ObservableList<WorkspaceModel.EntryView> tableItems = FXCollections.observableArrayList();
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ldb-io-worker");
        t.setDaemon(true);
        return t;
    });

    private DbSession session;
    private Path lastDirectory;
    private boolean showDeleted = true;
    private boolean verifyChecksums = false;
    private boolean busy = false;
    private SearchQuery lastQuery = SearchQuery.matchAll();

    // UI controls rebuilt cleanly when language switches
    private BorderPane root;
    private Button saveBtn;
    private Button discardBtn;
    private Button reloadBtn;
    private Button newEntryBtn;
    private Button deleteBtn;
    private Button bulkBtn;
    private Button themeToggleBtn;
    private RadioMenuItem darkThemeMenuItem;
    private RadioMenuItem lightThemeMenuItem;
    private MenuItem reloadMenuItem;
    private MenuItem saveMenuItem;
    private MenuItem saveSyncMenuItem;
    private MenuItem discardMenuItem;
    private MenuItem closeMenuItem;
    private MenuItem newEntryMenuItem;
    private MenuItem deleteMenuItem;
    private MenuItem revertMenuItem;
    private MenuItem bulkMenuItem;

    private HBox searchBox;
    private TextField searchField;
    private Button searchClearBtn;
    private ComboBox<SearchQuery.Mode> modeCombo;
    private ComboBox<SearchQuery.Target> targetCombo;
    private ToggleButton caseToggle;
    private ToggleButton dotAllToggle;
    private ToggleButton invertToggle;
    private Label filterErrorLabel;
    private Label matchCountLabel;
    private Button bulkMatchedBtn;

    private TableView<WorkspaceModel.EntryView> entriesTable;

    private VBox inspectorEditorBox;
    private VBox inspectorEmptyBox;
    private Label inspectorStatusBadge;
    private TextField keyField;
    private ToggleButton keyUtf8Toggle;
    private ToggleButton keyHexToggle;
    private Label keySizeLabel;
    private TextArea valueArea;
    private ToggleButton valUtf8Toggle;
    private ToggleButton valHexToggle;
    private Label valSizeLabel;
    private Label binaryWarningLabel;
    private Label inspectorErrorLabel;
    private Button applyEditBtn;
    private Button revertEntryBtn;
    private Button deleteEntryBtn;

    private WorkspaceModel.EntryView inspectedEntry;
    private boolean updatingInspector = false;

    private Region statusDot;
    private Label statusPathLabel;
    private Label statusStatsLabel;
    private Label statusMessageLabel;
    private ProgressIndicator busyIndicator;

    public MainWindow(Stage stage) {
        this.stage = stage;
        stage.setOnCloseRequest(event -> {
            if (!confirmUnsavedChanges()) {
                event.consume();
            }
        });
    }

    public void show() {
        Scene scene = new Scene(buildLayout(), 1220, 760);
        LdbEditorApp.applyTheme(scene);
        stage.setScene(scene);
        stage.setMinWidth(920);
        stage.setMinHeight(580);
        refreshAllState();
        stage.show();
    }

    public void shutdown() {
        closeSessionQuietly();
        dbExecutor.shutdownNow();
    }

    private BorderPane buildLayout() {
        root = new BorderPane();

        MenuBar menuBar = buildMenuBar();
        ToolBar toolBar = buildToolBar();
        VBox filterBar = buildFilterBar();
        VBox topBox = new VBox(menuBar, toolBar, filterBar);
        root.setTop(topBox);

        entriesTable = buildEntriesTable();
        StackPane inspectorPane = buildInspectorPane();

        SplitPane splitPane = new SplitPane(entriesTable, inspectorPane);
        splitPane.setOrientation(Orientation.HORIZONTAL);
        splitPane.setDividerPositions(0.56);
        root.setCenter(splitPane);

        root.setBottom(buildStatusBar());
        return root;
    }

    private MenuBar buildMenuBar() {
        Menu fileMenu = new Menu(I18n.t("menu.file"));
        MenuItem openItem = new MenuItem(I18n.t("menu.file.open"));
        openItem.setAccelerator(new KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN));
        openItem.setOnAction(e -> onOpenDatabase(false));

        MenuItem createItem = new MenuItem(I18n.t("menu.file.create"));
        createItem.setAccelerator(new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN));
        createItem.setOnAction(e -> onOpenDatabase(true));

        reloadMenuItem = new MenuItem(I18n.t("menu.file.reload"));
        reloadMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.F5));
        reloadMenuItem.setOnAction(e -> onReloadDatabase());

        saveMenuItem = new MenuItem(I18n.t("menu.file.save"));
        saveMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN));
        saveMenuItem.setOnAction(e -> onSaveChanges(false));

        saveSyncMenuItem = new MenuItem(I18n.t("menu.file.save_sync"));
        saveSyncMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN));
        saveSyncMenuItem.setOnAction(e -> onSaveChanges(true));

        discardMenuItem = new MenuItem(I18n.t("menu.file.discard"));
        discardMenuItem.setOnAction(e -> onDiscardAllChanges());

        closeMenuItem = new MenuItem(I18n.t("menu.file.close"));
        closeMenuItem.setOnAction(e -> onCloseDatabase());

        MenuItem exitItem = new MenuItem(I18n.t("menu.file.exit"));
        exitItem.setOnAction(e -> {
            if (confirmUnsavedChanges()) {
                stage.close();
            }
        });

        fileMenu.getItems().addAll(
                openItem, createItem, reloadMenuItem,
                new SeparatorMenuItem(),
                saveMenuItem, saveSyncMenuItem, discardMenuItem,
                new SeparatorMenuItem(),
                closeMenuItem, exitItem
        );

        Menu editMenu = new Menu(I18n.t("menu.edit"));
        newEntryMenuItem = new MenuItem(I18n.t("menu.edit.new_entry"));
        newEntryMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN));
        newEntryMenuItem.setOnAction(e -> onNewEntry(null, null));

        deleteMenuItem = new MenuItem(I18n.t("menu.edit.delete"));
        deleteMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.DELETE));
        deleteMenuItem.setOnAction(e -> onDeleteSelected());

        revertMenuItem = new MenuItem(I18n.t("menu.edit.revert"));
        revertMenuItem.setOnAction(e -> onRevertSelected());

        bulkMenuItem = new MenuItem(I18n.t("menu.edit.bulk"));
        bulkMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.H, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN));
        bulkMenuItem.setOnAction(e -> onBulkEdit());

        editMenu.getItems().addAll(
                newEntryMenuItem, deleteMenuItem, revertMenuItem,
                new SeparatorMenuItem(),
                bulkMenuItem
        );

        Menu viewMenu = new Menu(I18n.t("menu.view"));
        CheckMenuItem showDeletedItem = new CheckMenuItem(I18n.t("menu.view.show_deleted"));
        showDeletedItem.setSelected(showDeleted);
        showDeletedItem.selectedProperty().addListener((obs, o, n) -> {
            showDeleted = n;
            applyFilter();
        });

        CheckMenuItem verifyChecksumsItem = new CheckMenuItem(I18n.t("menu.view.verify_checksums"));
        verifyChecksumsItem.setSelected(verifyChecksums);
        verifyChecksumsItem.selectedProperty().addListener((obs, o, n) -> verifyChecksums = n);

        Menu themeMenu = new Menu(I18n.t("menu.view.theme"));
        ToggleGroup themeGroup = new ToggleGroup();
        darkThemeMenuItem = new RadioMenuItem(I18n.t("menu.view.theme.dark"));
        darkThemeMenuItem.setToggleGroup(themeGroup);
        darkThemeMenuItem.setSelected(LdbEditorApp.getTheme() == LdbEditorApp.Theme.DARK);
        darkThemeMenuItem.setOnAction(e -> switchTheme(LdbEditorApp.Theme.DARK));

        lightThemeMenuItem = new RadioMenuItem(I18n.t("menu.view.theme.light"));
        lightThemeMenuItem.setToggleGroup(themeGroup);
        lightThemeMenuItem.setSelected(LdbEditorApp.getTheme() == LdbEditorApp.Theme.LIGHT);
        lightThemeMenuItem.setOnAction(e -> switchTheme(LdbEditorApp.Theme.LIGHT));
        themeMenu.getItems().addAll(darkThemeMenuItem, lightThemeMenuItem);

        viewMenu.getItems().addAll(showDeletedItem, verifyChecksumsItem, new SeparatorMenuItem(), themeMenu);

        Menu settingsMenu = new Menu(I18n.t("menu.settings"));

        Menu langMenu = new Menu(I18n.t("menu.settings.language"));
        ToggleGroup langGroup = new ToggleGroup();
        RadioMenuItem ruItem = new RadioMenuItem("Русский");
        ruItem.setToggleGroup(langGroup);
        ruItem.setSelected(I18n.RU.equals(I18n.getLocale()));
        ruItem.setOnAction(e -> switchLanguage(I18n.RU));

        RadioMenuItem enItem = new RadioMenuItem("English");
        enItem.setToggleGroup(langGroup);
        enItem.setSelected(I18n.EN.equals(I18n.getLocale()));
        enItem.setOnAction(e -> switchLanguage(I18n.EN));
        langMenu.getItems().addAll(ruItem, enItem);

        settingsMenu.getItems().addAll(langMenu);

        return new MenuBar(fileMenu, editMenu, viewMenu, settingsMenu);
    }

    private ToolBar buildToolBar() {
        Button openBtn = new Button(I18n.t("toolbar.open"), UiIcons.create(UiIcons.FOLDER_OPEN, 15));
        openBtn.setTooltip(new Tooltip(I18n.t("menu.file.open")));
        openBtn.setOnAction(e -> onOpenDatabase(false));

        Button createBtn = new Button(I18n.t("toolbar.create"), UiIcons.create(UiIcons.FOLDER_PLUS, 15));
        createBtn.setTooltip(new Tooltip(I18n.t("menu.file.create")));
        createBtn.setOnAction(e -> onOpenDatabase(true));

        saveBtn = new Button(I18n.t("toolbar.save"), UiIcons.create(UiIcons.SAVE, 15));
        saveBtn.setTooltip(new Tooltip(I18n.t("menu.file.save")));
        saveBtn.setOnAction(e -> onSaveChanges(false));

        discardBtn = new Button(I18n.t("toolbar.discard"), UiIcons.create(UiIcons.UNDO, 15));
        discardBtn.getStyleClass().add("ghost-button");
        discardBtn.setTooltip(new Tooltip(I18n.t("menu.file.discard")));
        discardBtn.setOnAction(e -> onDiscardAllChanges());

        reloadBtn = new Button(I18n.t("toolbar.reload"), UiIcons.create(UiIcons.REFRESH, 15));
        reloadBtn.getStyleClass().add("ghost-button");
        reloadBtn.setTooltip(new Tooltip(I18n.t("menu.file.reload")));
        reloadBtn.setOnAction(e -> onReloadDatabase());

        newEntryBtn = new Button(I18n.t("toolbar.new_entry"), UiIcons.create(UiIcons.PLUS, 15));
        newEntryBtn.setTooltip(new Tooltip(I18n.t("menu.edit.new_entry")));
        newEntryBtn.setOnAction(e -> onNewEntry(null, null));

        deleteBtn = new Button(I18n.t("toolbar.delete"), UiIcons.create(UiIcons.TRASH, 15));
        deleteBtn.getStyleClass().add("ghost-button");
        deleteBtn.setTooltip(new Tooltip(I18n.t("menu.edit.delete")));
        deleteBtn.setOnAction(e -> onDeleteSelected());

        bulkBtn = new Button(I18n.t("toolbar.bulk"), UiIcons.create(UiIcons.LAYERS, 15));
        bulkBtn.setTooltip(new Tooltip(I18n.t("menu.edit.bulk")));
        bulkBtn.setOnAction(e -> onBulkEdit());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        themeToggleBtn = new Button();
        themeToggleBtn.getStyleClass().addAll("ghost-button", "icon-only-button");
        themeToggleBtn.setOnAction(e -> switchTheme(
                LdbEditorApp.getTheme() == LdbEditorApp.Theme.DARK
                        ? LdbEditorApp.Theme.LIGHT
                        : LdbEditorApp.Theme.DARK
        ));
        updateThemeToggleButton();

        return new ToolBar(
                openBtn, createBtn, new Separator(Orientation.VERTICAL),
                saveBtn, discardBtn, reloadBtn, new Separator(Orientation.VERTICAL),
                newEntryBtn, deleteBtn, bulkBtn,
                spacer, themeToggleBtn
        );
    }

    private VBox buildFilterBar() {
        searchField = new TextField(lastQuery.query());
        searchField.getStyleClass().addAll("mono", "search-inner-field");
        HBox.setHgrow(searchField, Priority.ALWAYS);

        searchClearBtn = new Button("", UiIcons.create(UiIcons.X_CLOSE, 13));
        searchClearBtn.getStyleClass().add("search-clear-btn");
        searchClearBtn.setTooltip(new Tooltip(I18n.t("filter.clear")));
        searchClearBtn.setFocusTraversable(false);
        searchClearBtn.setOnAction(e -> {
            searchField.clear();
            invertToggle.setSelected(false);
            applyFilter();
        });

        searchBox = new HBox(6, UiIcons.create(UiIcons.SEARCH, 14), searchField, searchClearBtn);
        searchBox.getStyleClass().add("search-box");
        searchBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(searchBox, Priority.ALWAYS);
        searchField.focusedProperty().addListener((obs, o, focused) -> {
            if (focused) {
                if (!searchBox.getStyleClass().contains("search-box-focused")) {
                    searchBox.getStyleClass().add("search-box-focused");
                }
            } else {
                searchBox.getStyleClass().remove("search-box-focused");
            }
        });

        modeCombo = new ComboBox<>();
        modeCombo.getItems().addAll(SearchQuery.Mode.values());
        modeCombo.setValue(lastQuery.mode());
        modeCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(SearchQuery.Mode m) {
                return m == null ? "" : modeLabel(m);
            }

            @Override
            public SearchQuery.Mode fromString(String s) {
                return null;
            }
        });

        targetCombo = new ComboBox<>();
        targetCombo.getItems().addAll(SearchQuery.Target.values());
        targetCombo.setValue(lastQuery.target());
        targetCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(SearchQuery.Target t) {
                return t == null ? "" : targetLabel(t);
            }

            @Override
            public SearchQuery.Target fromString(String s) {
                return null;
            }
        });

        caseToggle = new ToggleButton(I18n.t("filter.case_sensitive"));
        caseToggle.getStyleClass().add("filter-toggle");
        caseToggle.setSelected(lastQuery.caseSensitive());
        caseToggle.setTooltip(new Tooltip(I18n.t("filter.case_sensitive.tip")));

        dotAllToggle = new ToggleButton(I18n.t("filter.dotall"));
        dotAllToggle.getStyleClass().add("filter-toggle");
        dotAllToggle.setSelected(lastQuery.regexDotAll());
        dotAllToggle.setTooltip(new Tooltip(I18n.t("filter.dotall.tip")));

        invertToggle = new ToggleButton(I18n.t("filter.invert"));
        invertToggle.getStyleClass().add("filter-toggle");
        invertToggle.setSelected(lastQuery.invertMatch());
        invertToggle.setTooltip(new Tooltip(I18n.t("filter.invert.tip")));

        matchCountLabel = new Label();
        matchCountLabel.getStyleClass().add("count-chip");

        bulkMatchedBtn = new Button(I18n.t("filter.bulk_matched"), UiIcons.create(UiIcons.LAYERS, 14));
        bulkMatchedBtn.getStyleClass().add("compact-button");
        bulkMatchedBtn.setOnAction(e -> onBulkEdit());

        HBox row1 = new HBox(
                8,
                searchBox, modeCombo, targetCombo,
                caseToggle, dotAllToggle, invertToggle,
                new Separator(Orientation.VERTICAL),
                matchCountLabel, bulkMatchedBtn
        );
        row1.setAlignment(Pos.CENTER_LEFT);

        filterErrorLabel = new Label();
        filterErrorLabel.getStyleClass().add("error-label");
        filterErrorLabel.setVisible(false);
        filterErrorLabel.setManaged(false);

        Runnable syncFilterControls = () -> {
            SearchQuery.Mode m = modeCombo.getValue();
            boolean isHex = m == SearchQuery.Mode.HEX;
            boolean isRegex = m == SearchQuery.Mode.REGEX;
            caseToggle.setDisable(isHex);
            dotAllToggle.setDisable(!isRegex);
            if (isRegex) {
                searchField.setPromptText(I18n.t("filter.prompt.regex"));
            } else if (isHex) {
                searchField.setPromptText(I18n.t("filter.prompt.hex"));
            } else {
                searchField.setPromptText(I18n.t("filter.prompt.text"));
            }
            boolean hasQuery = !searchField.getText().isEmpty() || invertToggle.isSelected();
            searchClearBtn.setVisible(hasQuery);
            searchClearBtn.setManaged(hasQuery);
        };

        searchField.textProperty().addListener((obs, o, n) -> {
            syncFilterControls.run();
            applyFilter();
        });
        modeCombo.valueProperty().addListener((obs, o, n) -> {
            syncFilterControls.run();
            applyFilter();
        });
        targetCombo.valueProperty().addListener((obs, o, n) -> applyFilter());
        caseToggle.selectedProperty().addListener((obs, o, n) -> applyFilter());
        dotAllToggle.selectedProperty().addListener((obs, o, n) -> applyFilter());
        invertToggle.selectedProperty().addListener((obs, o, n) -> {
            syncFilterControls.run();
            applyFilter();
        });
        syncFilterControls.run();

        VBox box = new VBox(5, row1, filterErrorLabel);
        box.getStyleClass().add("filter-bar");
        return box;
    }

    private TableView<WorkspaceModel.EntryView> buildEntriesTable() {
        TableView<WorkspaceModel.EntryView> table = new TableView<>(tableItems);
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<WorkspaceModel.EntryView, WorkspaceModel.EntryStatus> statusCol =
                new TableColumn<>(I18n.t("table.col.status"));
        statusCol.setMinWidth(44);
        statusCol.setPrefWidth(48);
        statusCol.setMaxWidth(56);
        statusCol.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().status()));
        statusCol.setCellFactory(col -> new TableCell<>() {
            private final Label chip = new Label();

            {
                getStyleClass().add("col-status");
            }

            @Override
            protected void updateItem(WorkspaceModel.EntryStatus status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null || status == WorkspaceModel.EntryStatus.UNCHANGED) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                chip.getStyleClass().setAll("status-chip");
                switch (status) {
                    case ADDED -> {
                        chip.setText("+");
                        chip.getStyleClass().add("status-chip-added");
                    }
                    case MODIFIED -> {
                        chip.setText("~");
                        chip.getStyleClass().add("status-chip-modified");
                    }
                    case DELETED -> {
                        chip.setText("-");
                        chip.getStyleClass().add("status-chip-deleted");
                    }
                    case UNCHANGED -> {
                    }
                }
                setText(null);
                setGraphic(chip);
            }
        });

        TableColumn<WorkspaceModel.EntryView, String> keyCol = new TableColumn<>(I18n.t("table.col.key"));
        keyCol.setPrefWidth(220);
        keyCol.getStyleClass().add("mono");
        keyCol.setCellValueFactory(c -> new SimpleStringProperty(BinaryCodec.preview(c.getValue().key().bytes(), 120)));

        TableColumn<WorkspaceModel.EntryView, String> valCol = new TableColumn<>(I18n.t("table.col.value"));
        valCol.setPrefWidth(320);
        valCol.getStyleClass().add("mono");
        valCol.setCellValueFactory(c -> new SimpleStringProperty(BinaryCodec.preview(c.getValue().displayValue(), 160)));

        TableColumn<WorkspaceModel.EntryView, Integer> sizeCol = new TableColumn<>(I18n.t("table.col.size"));
        sizeCol.setMinWidth(74);
        sizeCol.setPrefWidth(84);
        sizeCol.setMaxWidth(110);
        sizeCol.getStyleClass().add("mono");
        sizeCol.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().displaySize()));
        sizeCol.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().addAll("col-size", "mono");
            }

            @Override
            protected void updateItem(Integer bytes, boolean empty) {
                super.updateItem(bytes, empty);
                setText(empty || bytes == null ? null : I18n.t("inspector.size", bytes));
            }
        });

        table.getColumns().addAll(List.of(statusCol, keyCol, valCol, sizeCol));

        table.setRowFactory(tv -> {
            TableRow<WorkspaceModel.EntryView> row = new TableRow<>() {
                @Override
                protected void updateItem(WorkspaceModel.EntryView item, boolean empty) {
                    super.updateItem(item, empty);
                    getStyleClass().removeAll("row-added", "row-modified", "row-deleted");
                    if (empty || item == null) return;
                    switch (item.status()) {
                        case ADDED -> getStyleClass().add("row-added");
                        case MODIFIED -> getStyleClass().add("row-modified");
                        case DELETED -> getStyleClass().add("row-deleted");
                        case UNCHANGED -> {
                        }
                    }
                }
            };
            ContextMenu ctx = buildRowContextMenu(row);
            row.contextMenuProperty().bind(
                    javafx.beans.binding.Bindings.when(row.emptyProperty())
                            .then((ContextMenu) null)
                            .otherwise(ctx)
            );
            return row;
        });

        table.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            showInInspector(newVal);
            updateActionAvailability();
        });

        return table;
    }

    private ContextMenu buildRowContextMenu(TableRow<WorkspaceModel.EntryView> row) {
        MenuItem duplicate = new MenuItem(I18n.t("table.ctx.duplicate"));
        duplicate.setOnAction(e -> {
            WorkspaceModel.EntryView item = row.getItem();
            if (item != null) {
                onNewEntry(item.key().bytes(), item.displayValue());
            }
        });

        MenuItem revert = new MenuItem(I18n.t("table.ctx.revert"));
        revert.setOnAction(e -> onRevertSelected());

        MenuItem delete = new MenuItem(I18n.t("table.ctx.delete"));
        delete.setOnAction(e -> onDeleteSelected());

        MenuItem copyKey = new MenuItem(I18n.t("table.ctx.copy_key"));
        copyKey.setOnAction(e -> {
            WorkspaceModel.EntryView item = row.getItem();
            if (item != null) copyToClipboard(BinaryCodec.decodeUtf8Lossy(item.key().bytes()));
        });

        MenuItem copyVal = new MenuItem(I18n.t("table.ctx.copy_value"));
        copyVal.setOnAction(e -> {
            WorkspaceModel.EntryView item = row.getItem();
            if (item != null) copyToClipboard(BinaryCodec.decodeUtf8Lossy(item.displayValue()));
        });

        MenuItem copyValHex = new MenuItem(I18n.t("table.ctx.copy_value_hex"));
        copyValHex.setOnAction(e -> {
            WorkspaceModel.EntryView item = row.getItem();
            if (item != null) copyToClipboard(BinaryCodec.toHex(item.displayValue()));
        });

        return new ContextMenu(duplicate, revert, delete, new SeparatorMenuItem(), copyKey, copyVal, copyValHex);
    }

    private StackPane buildInspectorPane() {
        javafx.scene.Node titleIcon = UiIcons.create(UiIcons.FILE_CODE, 16);
        titleIcon.getStyleClass().add("icon-accent");
        Label titleLabel = new Label(I18n.t("inspector.title"));
        titleLabel.getStyleClass().add("section-title");

        inspectorStatusBadge = new Label();
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(8, titleIcon, titleLabel, headerSpacer, inspectorStatusBadge);
        header.setAlignment(Pos.CENTER_LEFT);

        // Key controls
        ToggleGroup keyModeGroup = new ToggleGroup();
        keyUtf8Toggle = new ToggleButton(I18n.t("inspector.mode.utf8"));
        keyHexToggle = new ToggleButton(I18n.t("inspector.mode.hex"));
        keyUtf8Toggle.getStyleClass().add("segmented-toggle");
        keyHexToggle.getStyleClass().add("segmented-toggle");
        keyUtf8Toggle.setToggleGroup(keyModeGroup);
        keyHexToggle.setToggleGroup(keyModeGroup);
        keyUtf8Toggle.setSelected(true);
        HBox keySegment = new HBox(keyUtf8Toggle, keyHexToggle);
        keySegment.getStyleClass().add("segmented-group");

        Label keyFieldLabel = new Label(I18n.t("inspector.key"));
        keyFieldLabel.getStyleClass().add("field-label");
        keySizeLabel = new Label();
        keySizeLabel.getStyleClass().add("size-chip");

        Region keySpacer = new Region();
        HBox.setHgrow(keySpacer, Priority.ALWAYS);
        HBox keyHeader = new HBox(8, keyFieldLabel, keySizeLabel, keySpacer, keySegment);
        keyHeader.setAlignment(Pos.CENTER_LEFT);

        keyField = new TextField();
        keyField.getStyleClass().add("mono");

        keyModeGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null) {
                oldVal.setSelected(true);
                return;
            }
            if (!updatingInspector && inspectedEntry != null) {
                renderKeyField(inspectedEntry.key().bytes());
            }
        });

        // Value controls
        ToggleGroup valModeGroup = new ToggleGroup();
        valUtf8Toggle = new ToggleButton(I18n.t("inspector.mode.utf8"));
        valHexToggle = new ToggleButton(I18n.t("inspector.mode.hex"));
        valUtf8Toggle.getStyleClass().add("segmented-toggle");
        valHexToggle.getStyleClass().add("segmented-toggle");
        valUtf8Toggle.setToggleGroup(valModeGroup);
        valHexToggle.setToggleGroup(valModeGroup);
        valUtf8Toggle.setSelected(true);
        HBox valSegment = new HBox(valUtf8Toggle, valHexToggle);
        valSegment.getStyleClass().add("segmented-group");

        Label valFieldLabel = new Label(I18n.t("inspector.value"));
        valFieldLabel.getStyleClass().add("field-label");
        valSizeLabel = new Label();
        valSizeLabel.getStyleClass().add("size-chip");

        Button copyValBtn = new Button(I18n.t("inspector.copy"), UiIcons.create(UiIcons.COPY, 13));
        copyValBtn.getStyleClass().addAll("ghost-button", "compact-button");
        copyValBtn.setOnAction(e -> copyToClipboard(valueArea.getText()));

        Region valSpacer = new Region();
        HBox.setHgrow(valSpacer, Priority.ALWAYS);
        HBox valHeader = new HBox(8, valFieldLabel, valSizeLabel, valSpacer, copyValBtn, valSegment);
        valHeader.setAlignment(Pos.CENTER_LEFT);

        binaryWarningLabel = new Label(I18n.t("inspector.binary_warning"), UiIcons.create(UiIcons.ALERT_TRIANGLE, 15));
        binaryWarningLabel.getStyleClass().add("warning-banner");
        binaryWarningLabel.setMaxWidth(Double.MAX_VALUE);
        binaryWarningLabel.setWrapText(true);
        binaryWarningLabel.setVisible(false);
        binaryWarningLabel.setManaged(false);

        valueArea = new TextArea();
        valueArea.getStyleClass().add("mono");
        valueArea.setWrapText(false);
        VBox.setVgrow(valueArea, Priority.ALWAYS);
        valueArea.setOnKeyPressed(e -> {
            if (e.isShortcutDown() && e.getCode() == KeyCode.ENTER) {
                onApplyInspectorEdit();
                e.consume();
            }
        });

        valModeGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null) {
                oldVal.setSelected(true);
                return;
            }
            if (!updatingInspector && inspectedEntry != null) {
                renderValueField(inspectedEntry.displayValue());
            }
        });

        inspectorErrorLabel = new Label();
        inspectorErrorLabel.getStyleClass().add("error-label");
        inspectorErrorLabel.setWrapText(true);
        inspectorErrorLabel.setVisible(false);
        inspectorErrorLabel.setManaged(false);

        applyEditBtn = new Button(I18n.t("inspector.apply"), UiIcons.create(UiIcons.CHECK, 14));
        applyEditBtn.getStyleClass().add("primary-button");
        applyEditBtn.setOnAction(e -> onApplyInspectorEdit());

        revertEntryBtn = new Button(I18n.t("inspector.revert"), UiIcons.create(UiIcons.UNDO, 14));
        revertEntryBtn.setOnAction(e -> {
            if (inspectedEntry != null) {
                ByteArrayKey key = inspectedEntry.key();
                workspace.revert(key);
                setStatusMessage(I18n.t("statusbar.entries_reverted", 1));
                refreshAfterWorkspaceChange(key);
            }
        });

        Label shortcutHint = new Label(I18n.t("inspector.shortcut_apply"));
        shortcutHint.getStyleClass().add("shortcut-hint");

        deleteEntryBtn = new Button(I18n.t("inspector.delete"), UiIcons.create(UiIcons.TRASH, 14));
        deleteEntryBtn.getStyleClass().add("danger-button");
        deleteEntryBtn.setOnAction(e -> {
            if (inspectedEntry != null) {
                ByteArrayKey key = inspectedEntry.key();
                workspace.delete(key);
                setStatusMessage(I18n.t("statusbar.entries_deleted", 1));
                refreshAfterWorkspaceChange(key);
            }
        });

        Region btnSpacer = new Region();
        HBox.setHgrow(btnSpacer, Priority.ALWAYS);
        HBox footer = new HBox(8, applyEditBtn, revertEntryBtn, shortcutHint, btnSpacer, deleteEntryBtn);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("inspector-footer");

        VBox keySection = new VBox(6, keyHeader, keyField);
        VBox valSection = new VBox(6, valHeader, binaryWarningLabel, valueArea);
        VBox.setVgrow(valSection, Priority.ALWAYS);

        inspectorEditorBox = new VBox(12,
                header, new Separator(),
                keySection,
                valSection,
                inspectorErrorLabel, footer
        );
        inspectorEditorBox.getStyleClass().add("inspector-pane");

        inspectorEmptyBox = buildSimpleEmptyState(UiIcons.KEY, I18n.t("inspector.empty"));

        StackPane container = new StackPane(inspectorEmptyBox, inspectorEditorBox);
        container.getStyleClass().add("inspector-shell");
        inspectorEditorBox.setVisible(false);
        return container;
    }

    private HBox buildStatusBar() {
        statusDot = new Region();
        statusDot.getStyleClass().add("status-dot");

        statusPathLabel = new Label(I18n.t("statusbar.no_db"));
        statusPathLabel.getStyleClass().add("mono");

        statusStatsLabel = new Label();
        statusStatsLabel.getStyleClass().add("muted-label");

        statusMessageLabel = new Label(I18n.t("statusbar.ready"));
        statusMessageLabel.getStyleClass().add("muted-label");

        busyIndicator = new ProgressIndicator();
        busyIndicator.setPrefSize(14, 14);
        busyIndicator.setVisible(false);
        busyIndicator.setManaged(false);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(
                10,
                busyIndicator, statusDot, statusPathLabel,
                new Separator(Orientation.VERTICAL),
                statusStatsLabel, spacer, statusMessageLabel
        );
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("status-bar");
        return bar;
    }

    private StackPane buildWelcomePlaceholder() {
        StackPane iconBadge = new StackPane(UiIcons.create(UiIcons.DATABASE, 26, 1.7));
        iconBadge.getStyleClass().add("empty-icon-badge");

        Label title = new Label(I18n.t("table.empty.no_db.title"));
        title.getStyleClass().add("welcome-title");

        Label subtitle = new Label(I18n.t("table.empty.no_db.subtitle"));
        subtitle.getStyleClass().add("muted-label");
        subtitle.setWrapText(true);
        subtitle.setAlignment(Pos.CENTER);

        Button open = new Button(I18n.t("toolbar.open"), UiIcons.create(UiIcons.FOLDER_OPEN, 15));
        open.getStyleClass().add("primary-button");
        open.setOnAction(e -> onOpenDatabase(false));

        Button create = new Button(I18n.t("toolbar.create"), UiIcons.create(UiIcons.FOLDER_PLUS, 15));
        create.setOnAction(e -> onOpenDatabase(true));

        HBox buttons = new HBox(10, open, create);
        buttons.setAlignment(Pos.CENTER);
        VBox.setMargin(buttons, new Insets(6, 0, 0, 0));

        VBox card = new VBox(10, iconBadge, title, subtitle, buttons);
        card.getStyleClass().add("welcome-card");

        StackPane wrapper = new StackPane(card);
        wrapper.getStyleClass().add("welcome-pane");
        return wrapper;
    }

    private VBox buildSimpleEmptyState(String iconPath, String message) {
        StackPane iconBadge = new StackPane(UiIcons.create(iconPath, 22, 1.7));
        iconBadge.getStyleClass().add("empty-icon-badge");

        Label label = new Label(message);
        label.getStyleClass().add("muted-label");
        label.setWrapText(true);
        label.setMaxWidth(320);
        label.setAlignment(Pos.CENTER);
        label.setStyle("-fx-text-alignment: center;");

        VBox box = new VBox(10, iconBadge, label);
        box.getStyleClass().add("empty-state-box");
        return box;
    }

    private void onOpenDatabase(boolean createMode) {
        if (busy || !confirmUnsavedChanges()) {
            return;
        }
        Optional<OpenCreateDialog.Result> choice = OpenCreateDialog.show(stage, createMode, lastDirectory);
        if (choice.isEmpty()) {
            return;
        }
        OpenCreateDialog.Result req = choice.get();
        lastDirectory = req.path().getParent() != null ? req.path().getParent() : req.path();

        setBusy(true, I18n.t("statusbar.loading"));
        runAsync(() -> {
            MultiLevelDbSession newSession = createMode
                    ? MultiLevelDbSession.create(req.path(), req.compression())
                    : MultiLevelDbSession.open(req.path(), req.createIfMissing(), req.compression());
            List<DbEntry> entries = newSession.readAll(verifyChecksums);
            return new OpenedDb(newSession, entries);
        }, opened -> {
            closeSessionQuietly();
            session = opened.session();
            workspace.load(opened.entries());
            setBusy(false, createMode
                    ? I18n.t("statusbar.created", session.path())
                    : I18n.t("statusbar.opened", session.path(), opened.entries().size()));
            refreshAllState();
        }, error -> {
            setBusy(false, I18n.t("statusbar.ready"));
            handleDatabaseError(error, null);
        });
    }

    private void onReloadDatabase() {
        if (busy || session == null || !confirmUnsavedChanges()) {
            return;
        }
        DbSession active = session;
        setBusy(true, I18n.t("statusbar.loading"));
        runAsync(() -> active.readAll(verifyChecksums), entries -> {
            workspace.load(entries);
            setBusy(false, I18n.t("statusbar.reloaded", entries.size()));
            refreshAllState();
        }, error -> {
            setBusy(false, I18n.t("statusbar.ready"));
            refreshAllState();
            handleDatabaseError(error, null);
        });
    }

    private void onSaveChanges(boolean sync) {
        if (busy || session == null || !workspace.hasUnsavedChanges()) {
            return;
        }
        int pending = workspace.dirtyCount();
        DbSession active = session;
        List<DbSession.Mutation> mutations = workspace.pendingMutations();
        setBusy(true, I18n.t("statusbar.saving", pending));
        runAsync(() -> {
            active.applyBatch(mutations, sync);
            return active.readAll(verifyChecksums);
        }, refreshed -> {
            ByteArrayKey selectedKey = inspectedEntry != null ? inspectedEntry.key() : null;
            workspace.load(refreshed);
            setBusy(false, I18n.t("statusbar.saved", pending));
            refreshAfterWorkspaceChange(selectedKey);
        }, error -> {
            setBusy(false, I18n.t("statusbar.ready"));
            refreshAllState();
            handleDatabaseError(error, null);
        });
    }

    private void onDiscardAllChanges() {
        if (busy || !workspace.hasUnsavedChanges()) {
            return;
        }
        ByteArrayKey selectedKey = inspectedEntry != null ? inspectedEntry.key() : null;
        workspace.revertAll();
        setStatusMessage(I18n.t("statusbar.discarded"));
        refreshAfterWorkspaceChange(selectedKey);
    }

    private void onCloseDatabase() {
        if (busy || session == null || !confirmUnsavedChanges()) {
            return;
        }
        closeSessionQuietly();
        workspace.clear();
        inspectedEntry = null;
        setStatusMessage(I18n.t("statusbar.closed"));
        refreshAllState();
    }

    private void onNewEntry(byte[] initialKey, byte[] initialValue) {
        if (busy || session == null) {
            return;
        }
        Optional<NewEntryDialog.Result> res = NewEntryDialog.show(stage, workspace, initialKey, initialValue);
        if (res.isEmpty()) {
            return;
        }
        NewEntryDialog.Result entry = res.get();
        workspace.put(entry.key(), entry.value());
        setStatusMessage(I18n.t("statusbar.entry_applied", BinaryCodec.preview(entry.key().bytes(), 48)));
        refreshAfterWorkspaceChange(entry.key());
    }

    private void onDeleteSelected() {
        if (busy || session == null) {
            return;
        }
        List<WorkspaceModel.EntryView> selected = new ArrayList<>(entriesTable.getSelectionModel().getSelectedItems());
        if (selected.isEmpty()) {
            return;
        }
        for (WorkspaceModel.EntryView entry : selected) {
            workspace.delete(entry.key());
        }
        setStatusMessage(I18n.t("statusbar.entries_deleted", selected.size()));
        refreshAfterWorkspaceChange(selected.size() == 1 ? selected.getFirst().key() : null);
    }

    private void onRevertSelected() {
        if (busy || session == null) {
            return;
        }
        List<WorkspaceModel.EntryView> selected = new ArrayList<>(entriesTable.getSelectionModel().getSelectedItems());
        if (selected.isEmpty()) {
            return;
        }
        for (WorkspaceModel.EntryView entry : selected) {
            workspace.revert(entry.key());
        }
        setStatusMessage(I18n.t("statusbar.entries_reverted", selected.size()));
        refreshAfterWorkspaceChange(selected.size() == 1 ? selected.getFirst().key() : null);
    }

    private void onApplyInspectorEdit() {
        if (busy || session == null || inspectedEntry == null) {
            return;
        }
        setInspectorError("");
        byte[] newKeyBytes;
        byte[] newValBytes;
        try {
            newKeyBytes = keyHexToggle.isSelected()
                    ? BinaryCodec.fromHex(keyField.getText())
                    : BinaryCodec.encodeUtf8(keyField.getText());
            newValBytes = valHexToggle.isSelected()
                    ? BinaryCodec.fromHex(valueArea.getText())
                    : BinaryCodec.encodeUtf8(valueArea.getText());
        } catch (IllegalArgumentException ex) {
            setInspectorError(I18n.t("inspector.error.invalid_hex", ex.getMessage()));
            return;
        }

        ByteArrayKey oldKey = inspectedEntry.key();
        ByteArrayKey newKey = ByteArrayKey.of(newKeyBytes);
        if (!oldKey.equals(newKey) && workspace.containsActiveKey(newKey)) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.initOwner(stage);
            confirm.setTitle(I18n.t("inspector.confirm_overwrite.title"));
            confirm.setHeaderText(I18n.t("inspector.confirm_overwrite.header"));
            confirm.setContentText(I18n.t("inspector.confirm_overwrite.content", BinaryCodec.preview(newKeyBytes, 64)));
            LdbEditorApp.applyTheme(confirm.getDialogPane());
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
                return;
            }
        }

        workspace.rename(oldKey, newKey, newValBytes);
        setStatusMessage(I18n.t("statusbar.entry_applied", BinaryCodec.preview(newKeyBytes, 48)));
        refreshAfterWorkspaceChange(newKey);
    }

    private void onBulkEdit() {
        if (busy || session == null) {
            return;
        }
        List<WorkspaceModel.EntryView> filtered = new ArrayList<>(tableItems);
        List<WorkspaceModel.EntryView> selected = new ArrayList<>(entriesTable.getSelectionModel().getSelectedItems());
        Optional<BulkEditDialog.Outcome> outcomeOpt = BulkEditDialog.show(stage, workspace, filtered, selected, lastQuery);
        if (outcomeOpt.isEmpty()) {
            return;
        }
        BulkEditDialog.Outcome outcome = outcomeOpt.get();
        int applied = BulkEditPlanner.applyToWorkspace(workspace, outcome.plan());
        if (!outcome.writeImmediately()) {
            setStatusMessage(I18n.t("statusbar.bulk_staged", applied));
            refreshAfterWorkspaceChange(null);
            return;
        }

        DbSession active = session;
        List<DbSession.Mutation> mutations = workspace.pendingMutations();
        setBusy(true, I18n.t("statusbar.saving", mutations.size()));
        runAsync(() -> {
            active.applyBatch(mutations, false);
            return active.readAll(verifyChecksums);
        }, refreshed -> {
            workspace.load(refreshed);
            setBusy(false, I18n.t("statusbar.bulk_written", applied));
            refreshAllState();
        }, error -> {
            setBusy(false, I18n.t("statusbar.ready"));
            refreshAllState();
            handleDatabaseError(error, null);
        });
    }

    private void switchTheme(LdbEditorApp.Theme theme) {
        LdbEditorApp.setTheme(theme);
        LdbEditorApp.applyTheme(stage.getScene());
        if (darkThemeMenuItem != null && lightThemeMenuItem != null) {
            darkThemeMenuItem.setSelected(theme == LdbEditorApp.Theme.DARK);
            lightThemeMenuItem.setSelected(theme == LdbEditorApp.Theme.LIGHT);
        }
        updateThemeToggleButton();
    }

    private void updateThemeToggleButton() {
        if (themeToggleBtn == null) {
            return;
        }
        boolean isDark = LdbEditorApp.getTheme() == LdbEditorApp.Theme.DARK;
        themeToggleBtn.setGraphic(UiIcons.create(isDark ? UiIcons.SUN : UiIcons.MOON, 15));
        themeToggleBtn.setTooltip(new Tooltip(I18n.t(isDark ? "toolbar.theme.to_light" : "toolbar.theme.to_dark")));
    }

    private void switchLanguage(Locale locale) {
        if (I18n.getLocale().equals(locale)) {
            return;
        }
        ByteArrayKey selectedKey = inspectedEntry != null ? inspectedEntry.key() : null;
        I18n.setLocale(locale);
        Scene scene = stage.getScene();
        if (scene != null) {
            scene.setRoot(buildLayout());
            LdbEditorApp.applyThemeClass(scene.getRoot());
            refreshAllState();
            if (selectedKey != null) {
                selectKeyInTable(selectedKey);
            }
        }
    }

    private void applyFilter() {
        lastQuery = new SearchQuery(
                searchField.getText(),
                modeCombo.getValue(),
                targetCombo.getValue(),
                caseToggle.isSelected(),
                dotAllToggle.isSelected(),
                invertToggle.isSelected()
        );

        searchBox.getStyleClass().remove("invalid-input");
        filterErrorLabel.setVisible(false);
        filterErrorLabel.setManaged(false);

        if (session == null) {
            tableItems.clear();
            entriesTable.setPlaceholder(buildWelcomePlaceholder());
            matchCountLabel.setText(I18n.t("filter.count", 0, 0));
            updateActionAvailability();
            return;
        }

        List<WorkspaceModel.EntryView> allEntries = workspace.entries(showDeleted);
        EntryMatcher matcher;
        try {
            matcher = EntryMatcher.compile(lastQuery);
        } catch (EntryMatcher.InvalidQueryException ex) {
            searchBox.getStyleClass().add("invalid-input");
            filterErrorLabel.setText(ex.getMessage());
            filterErrorLabel.setVisible(true);
            filterErrorLabel.setManaged(true);
            return;
        }

        List<WorkspaceModel.EntryView> matched = allEntries.stream().filter(matcher).toList();
        ByteArrayKey prevSelected = inspectedEntry != null ? inspectedEntry.key() : null;
        tableItems.setAll(matched);
        matchCountLabel.setText(I18n.t("filter.count", matched.size(), allEntries.size()));

        if (allEntries.isEmpty()) {
            entriesTable.setPlaceholder(buildSimpleEmptyState(UiIcons.DATABASE, I18n.t("table.empty.no_entries")));
        } else if (matched.isEmpty()) {
            entriesTable.setPlaceholder(buildSimpleEmptyState(UiIcons.SEARCH, I18n.t("table.empty.no_matches")));
        }

        if (prevSelected != null) {
            selectKeyInTable(prevSelected);
        } else {
            showInInspector(null);
        }
        updateActionAvailability();
    }

    private void refreshAllState() {
        applyFilter();
        updateWindowTitleAndStatus();
        updateActionAvailability();
    }

    private void refreshAfterWorkspaceChange(ByteArrayKey keyToSelect) {
        applyFilter();
        if (keyToSelect != null) {
            selectKeyInTable(keyToSelect);
        } else {
            showInInspector(entriesTable.getSelectionModel().getSelectedItem());
        }
        updateWindowTitleAndStatus();
        updateActionAvailability();
    }

    private void selectKeyInTable(ByteArrayKey key) {
        for (int i = 0; i < tableItems.size(); i++) {
            if (tableItems.get(i).key().equals(key)) {
                entriesTable.getSelectionModel().clearAndSelect(i);
                showInInspector(tableItems.get(i));
                return;
            }
        }
        showInInspector(null);
    }

    private void showInInspector(WorkspaceModel.EntryView entry) {
        inspectedEntry = entry;
        setInspectorError("");
        if (entry == null) {
            inspectorEditorBox.setVisible(false);
            inspectorEmptyBox.setVisible(true);
            return;
        }
        updatingInspector = true;
        try {
            inspectorEmptyBox.setVisible(false);
            inspectorEditorBox.setVisible(true);

            byte[] keyBytes = entry.key().bytes();
            byte[] valBytes = entry.displayValue();

            boolean keyUtf8 = BinaryCodec.isLikelyUtf8Text(keyBytes);
            boolean valUtf8 = BinaryCodec.isLikelyUtf8Text(valBytes);
            keyUtf8Toggle.setSelected(keyUtf8);
            keyHexToggle.setSelected(!keyUtf8);
            valUtf8Toggle.setSelected(valUtf8);
            valHexToggle.setSelected(!valUtf8);

            renderKeyField(keyBytes);
            renderValueField(valBytes);
            updateInspectorBadge(entry.status());

            boolean isDeleted = entry.status() == WorkspaceModel.EntryStatus.DELETED;
            keyField.setEditable(!isDeleted);
            valueArea.setEditable(!isDeleted);
            applyEditBtn.setDisable(isDeleted || busy);
            deleteEntryBtn.setDisable(isDeleted || busy);
            revertEntryBtn.setDisable(entry.status() == WorkspaceModel.EntryStatus.UNCHANGED || busy);
        } finally {
            updatingInspector = false;
        }
    }

    private void renderKeyField(byte[] keyBytes) {
        keySizeLabel.setText(I18n.t("inspector.size", keyBytes.length));
        if (keyHexToggle.isSelected()) {
            keyField.setText(BinaryCodec.toHex(keyBytes));
        } else {
            keyField.setText(BinaryCodec.decodeUtf8Lossy(keyBytes));
        }
    }

    private void renderValueField(byte[] valBytes) {
        valSizeLabel.setText(I18n.t("inspector.size", valBytes.length));
        boolean isBinary = !BinaryCodec.isLikelyUtf8Text(valBytes);
        boolean showBinaryWarn = isBinary && valUtf8Toggle.isSelected();
        binaryWarningLabel.setVisible(showBinaryWarn);
        binaryWarningLabel.setManaged(showBinaryWarn);
        if (valHexToggle.isSelected()) {
            valueArea.setText(BinaryCodec.toHex(valBytes));
        } else {
            valueArea.setText(BinaryCodec.decodeUtf8Lossy(valBytes));
        }
    }

    private void updateInspectorBadge(WorkspaceModel.EntryStatus status) {
        inspectorStatusBadge.getStyleClass().removeAll("badge-unchanged", "badge-added", "badge-modified", "badge-deleted");
        switch (status) {
            case UNCHANGED -> {
                inspectorStatusBadge.getStyleClass().add("badge-unchanged");
                inspectorStatusBadge.setText(I18n.t("status.badge.unchanged"));
            }
            case ADDED -> {
                inspectorStatusBadge.getStyleClass().add("badge-added");
                inspectorStatusBadge.setText(I18n.t("status.badge.added"));
            }
            case MODIFIED -> {
                inspectorStatusBadge.getStyleClass().add("badge-modified");
                inspectorStatusBadge.setText(I18n.t("status.badge.modified"));
            }
            case DELETED -> {
                inspectorStatusBadge.getStyleClass().add("badge-deleted");
                inspectorStatusBadge.setText(I18n.t("status.badge.deleted"));
            }
        }
    }

    private void setInspectorError(String message) {
        boolean hasError = message != null && !message.isBlank();
        inspectorErrorLabel.setText(hasError ? message : "");
        inspectorErrorLabel.setVisible(hasError);
        inspectorErrorLabel.setManaged(hasError);
    }

    private void updateWindowTitleAndStatus() {
        statusDot.getStyleClass().removeAll("status-dot-connected", "status-dot-dirty");
        if (session == null) {
            stage.setTitle(I18n.t("app.title"));
            statusPathLabel.setText(I18n.t("statusbar.no_db"));
            statusStatsLabel.setText("");
            saveBtn.setText(I18n.t("toolbar.save"));
            saveBtn.getStyleClass().remove("accent-save-button");
            return;
        }
        String name = session.path().getFileName() != null
                ? session.path().getFileName().toString()
                : session.path().toString();
        boolean dirty = workspace.hasUnsavedChanges();
        stage.setTitle(I18n.t(dirty ? "app.title.db.dirty" : "app.title.db", name));
        statusPathLabel.setText(session.path().toString());
        statusStatsLabel.setText(I18n.t("statusbar.stats", workspace.totalActiveCount(), workspace.dirtyCount()));
        statusDot.getStyleClass().add(dirty ? "status-dot-dirty" : "status-dot-connected");

        if (dirty) {
            saveBtn.setText(I18n.t("toolbar.save.dirty", workspace.dirtyCount()));
            if (!saveBtn.getStyleClass().contains("accent-save-button")) {
                saveBtn.getStyleClass().add("accent-save-button");
            }
        } else {
            saveBtn.setText(I18n.t("toolbar.save"));
            saveBtn.getStyleClass().remove("accent-save-button");
        }
    }

    private void updateActionAvailability() {
        boolean hasDb = session != null;
        boolean dirty = workspace.hasUnsavedChanges();
        boolean hasSelection = entriesTable != null && !entriesTable.getSelectionModel().getSelectedItems().isEmpty();
        boolean hasFilteredActive = tableItems.stream().anyMatch(e -> e.status() != WorkspaceModel.EntryStatus.DELETED);

        saveBtn.setDisable(busy || !hasDb || !dirty);
        discardBtn.setDisable(busy || !hasDb || !dirty);
        reloadBtn.setDisable(busy || !hasDb);
        newEntryBtn.setDisable(busy || !hasDb);
        deleteBtn.setDisable(busy || !hasDb || !hasSelection);
        bulkBtn.setDisable(busy || !hasDb || !hasFilteredActive);
        bulkMatchedBtn.setDisable(busy || !hasDb || !hasFilteredActive);

        reloadMenuItem.setDisable(busy || !hasDb);
        saveMenuItem.setDisable(busy || !hasDb || !dirty);
        saveSyncMenuItem.setDisable(busy || !hasDb || !dirty);
        discardMenuItem.setDisable(busy || !hasDb || !dirty);
        closeMenuItem.setDisable(busy || !hasDb);
        newEntryMenuItem.setDisable(busy || !hasDb);
        deleteMenuItem.setDisable(busy || !hasDb || !hasSelection);
        revertMenuItem.setDisable(busy || !hasDb || !hasSelection);
        bulkMenuItem.setDisable(busy || !hasDb || !hasFilteredActive);
    }

    private boolean confirmUnsavedChanges() {
        if (session == null || !workspace.hasUnsavedChanges()) {
            return true;
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(stage);
        alert.setTitle(I18n.t("dialog.unsaved.title"));
        alert.setHeaderText(I18n.t("dialog.unsaved.header", workspace.dirtyCount()));
        alert.setContentText(I18n.t("dialog.unsaved.content"));
        LdbEditorApp.applyTheme(alert.getDialogPane());

        ButtonType saveType = new ButtonType(I18n.t("dialog.unsaved.save"), ButtonBar.ButtonData.YES);
        ButtonType discardType = new ButtonType(I18n.t("dialog.unsaved.discard"), ButtonBar.ButtonData.NO);
        ButtonType cancelType = new ButtonType(I18n.t("dialog.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(saveType, discardType, cancelType);

        ButtonType choice = alert.showAndWait().orElse(cancelType);
        if (choice == discardType) {
            workspace.revertAll();
            return true;
        }
        if (choice == saveType) {
            try {
                workspace.commit(session, false);
                return true;
            } catch (Throwable ex) {
                handleDatabaseError(ex, null);
                return false;
            }
        }
        return false;
    }

    private void handleDatabaseError(Throwable error, Runnable unused) {
        String msg = switch (error) {
            case LockedException le -> I18n.t("error.db.locked", le.getMessage());
            case CorruptionException ce -> I18n.t("error.db.corruption", ce.getMessage());
            case IoException ie -> I18n.t("error.db.io", ie.getMessage());
            case DbException de -> I18n.t("error.db.generic", de.getMessage());
            default -> I18n.t("error.db.generic", error.getMessage() != null ? error.getMessage() : error.toString());
        };
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle(I18n.t("dialog.error.title"));
        alert.setHeaderText(null);
        alert.setContentText(msg);
        LdbEditorApp.applyTheme(alert.getDialogPane());
        alert.showAndWait();
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        busyIndicator.setVisible(value);
        busyIndicator.setManaged(value);
        setStatusMessage(message);
        updateActionAvailability();
    }

    private void setStatusMessage(String message) {
        if (statusMessageLabel != null) {
            statusMessageLabel.setText(message);
        }
    }

    private <T> void runAsync(
            Supplier<T> work,
            java.util.function.Consumer<T> onSuccess,
            java.util.function.Consumer<Throwable> onError
    ) {
        dbExecutor.submit(() -> {
            try {
                T result = work.get();
                Platform.runLater(() -> onSuccess.accept(result));
            } catch (Throwable t) {
                Platform.runLater(() -> onError.accept(t));
            }
        });
    }

    private void closeSessionQuietly() {
        if (session != null) {
            try {
                session.close();
            } catch (Exception ignored) {
                // ignore close errors during teardown
            }
            session = null;
        }
    }

    private static void copyToClipboard(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text != null ? text : "");
        Clipboard.getSystemClipboard().setContent(content);
    }

    private static String modeLabel(SearchQuery.Mode mode) {
        return switch (mode) {
            case CONTAINS -> I18n.t("filter.mode.contains");
            case PREFIX -> I18n.t("filter.mode.prefix");
            case EXACT -> I18n.t("filter.mode.exact");
            case REGEX -> I18n.t("filter.mode.regex");
            case HEX -> I18n.t("filter.mode.hex");
        };
    }

    private static String targetLabel(SearchQuery.Target target) {
        return switch (target) {
            case KEY_AND_VALUE -> I18n.t("filter.target.both");
            case KEY -> I18n.t("filter.target.key");
            case VALUE -> I18n.t("filter.target.value");
        };
    }

    private record OpenedDb(MultiLevelDbSession session, List<DbEntry> entries) {
    }
}

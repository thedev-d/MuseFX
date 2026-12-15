import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.NativeHookException;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.TrayIcon;
import javax.imageio.ImageIO;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.RotateTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.image.Image;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.ImagePattern;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;
import uk.co.caprica.vlcj.factory.MediaPlayerFactory;
import uk.co.caprica.vlcj.media.Media;
import uk.co.caprica.vlcj.media.Meta;
import uk.co.caprica.vlcj.player.base.Equalizer;
import uk.co.caprica.vlcj.player.component.AudioPlayerComponent;
import uk.co.caprica.vlcj.player.base.MediaPlayer;
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.prefs.Preferences;
import java.util.stream.Stream;

public class Main extends Application {

    private MediaPlayerFactory globalFactory;
    private AudioPlayerComponent playerA;
    private AudioPlayerComponent playerB;
    private AudioPlayerComponent activePlayer;
    private AudioPlayerComponent nextPlayer;
    private final int CROSSFADE_MS = 5000; // 5-second overlap
    private Equalizer equalizer;
    private Stage eqStage;
    private boolean isCrossfading = false;

    private Label statusLabel, timeLabel, trackTitleLabel, artistAlbumLabel, volLabel;
    private Slider timeSlider, volumeSlider;
    private Rectangle coverRect;
    private Button playPauseButton;
    private Stage mainStage;
    private Rectangle animatedBg;

    // EQ Sliders for updating from presets
    private List<Slider> eqSliders = new ArrayList<>();
    private Slider preampSlider;

    private boolean isUserSeeking = false;
    private boolean isRepeat = false;
    private boolean isShuffle = false;
    private String currentFilePath;
    private String currentTelemetry = "";
    private final Preferences prefs = Preferences.userNodeForPackage(Main.class);
    private static final String LAST_DIR_KEY = "last_opened_dir";

    private ObservableList<Track> playlist;
    private FilteredList<Track> filteredPlaylist;
    private ListView<Track> playlistView;
    private final Random random = new Random();

    // Visualizer
    private List<Label> vizBars = new ArrayList<>();
    private Timeline vizTimeline;

    // Icons
    private static final String ICON_PLAY = "▶";
    private static final String ICON_PAUSE = "⏸";
    private static final String ICON_STOP = "⏹";
    private static final String ICON_REPEAT = "🔁";
    private static final String ICON_SHUFFLE = "🔀";

    private void refreshPresets(ComboBox<String> combo, String selectName) {
        combo.getItems().clear();
        combo.getItems().addAll(globalFactory.equalizer().presets());
        try {
            for (String key : prefs.keys()) {
                if (key.startsWith("EQ_")) {
                    combo.getItems().add(key.substring(3));
                }
            }
        } catch (Exception ex) { ex.printStackTrace(); }

        if (selectName != null) {
            combo.setValue(selectName);
        }
    }

    @Override
    public void start(Stage primaryStage) {
        this.mainStage = primaryStage;

        // Initialize Core Engine and EQ
        // Initialize Core Engine and Dual Players
        globalFactory = new MediaPlayerFactory();
        playerA = new AudioPlayerComponent();
        playerB = new AudioPlayerComponent();

// Set the active player to A on startup
        activePlayer = playerA;
        nextPlayer = playerB;

// Apply EQ to both players so the sound signature remains consistent during the fade
        equalizer = globalFactory.equalizer().newEqualizer();
        playerA.mediaPlayer().audio().setEqualizer(equalizer);
        playerB.mediaPlayer().audio().setEqualizer(equalizer);

        // 1. Ambient Background
        StackPane superRoot = new StackPane();
        animatedBg = new Rectangle(3000, 3000);
        animatedBg.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.REFLECT,
                new Stop(0, Color.web("#1e1024")),
                new Stop(0.4, Color.web("#3b1842")),
                new Stop(1, Color.web("#110a17"))
        ));
        animatedBg.setEffect(new GaussianBlur(90));

        RotateTransition rt = new RotateTransition(Duration.seconds(80), animatedBg);
        rt.setByAngle(360);
        rt.setCycleCount(Animation.INDEFINITE);
        rt.setInterpolator(Interpolator.LINEAR);
        rt.play();

        BorderPane uiPane = new BorderPane();
        uiPane.getStyleClass().add("root-pane");

        // 2. Expanded Menu Bar
        MenuBar menuBar = new MenuBar();

        // --- File Menu ---
        Menu fileMenu = new Menu("File");
        MenuItem openFileItem = new MenuItem("Open Single File...");
        openFileItem.setAccelerator(javafx.scene.input.KeyCombination.keyCombination("Ctrl+O"));

        MenuItem addFolderItem = new MenuItem("Add Folder to Library...");
        addFolderItem.setAccelerator(javafx.scene.input.KeyCombination.keyCombination("Ctrl+Shift+O"));

        MenuItem exitItem = new MenuItem("Exit");
        exitItem.setAccelerator(javafx.scene.input.KeyCombination.keyCombination("Ctrl+Q"));

        openFileItem.setOnAction(e -> openFileAndPlay());
        addFolderItem.setOnAction(e -> openDirectory());
        exitItem.setOnAction(e -> {
            playerA.release();
            playerB.release();
            globalFactory.release();
            Platform.exit();
        });
        fileMenu.getItems().addAll(openFileItem, addFolderItem, new SeparatorMenuItem(), exitItem);

        // --- View Menu ---
        Menu viewMenu = new Menu("View");
        MenuItem eqItem = new MenuItem("Graphic Equalizer");
        eqItem.setAccelerator(javafx.scene.input.KeyCombination.keyCombination("Ctrl+E"));
        eqItem.setOnAction(e -> showEqualizerWindow());

        // Dynamic Themes
        Menu themeMenu = new Menu("Themes");
        MenuItem themePurple = new MenuItem("Midnight Purple (Default)");
        themePurple.setOnAction(e -> applyTheme(animatedBg, "#1e1024", "#3b1842", "#110a17"));

        MenuItem themeCyber = new MenuItem("Cyberpunk");
        themeCyber.setOnAction(e -> applyTheme(animatedBg, "#0d0221", "#ff007f", "#240046"));

        MenuItem themeOcean = new MenuItem("Deep Ocean");
        themeOcean.setOnAction(e -> applyTheme(animatedBg, "#001220", "#005a87", "#000a12"));

        MenuItem themeForest = new MenuItem("Dark Forest");
        themeForest.setOnAction(e -> applyTheme(animatedBg, "#0d1f15", "#1e5c3a", "#050f09"));

        MenuItem themeBlood = new MenuItem("Crimson Blood");
        themeBlood.setOnAction(e -> applyTheme(animatedBg, "#1a0505", "#7a1010", "#0a0000"));

        themeMenu.getItems().addAll(themePurple, themeCyber, themeOcean, themeForest, themeBlood);

        // Dynamic Fonts
        Menu fontMenu = new Menu("Fonts");
        MenuItem fontConsolas = new MenuItem("Consolas (Terminal)");
        fontConsolas.setOnAction(e -> uiPane.setStyle("-fx-font-family: 'Consolas', monospace;"));

        MenuItem fontArial = new MenuItem("Arial (Clean)");
        fontArial.setOnAction(e -> uiPane.setStyle("-fx-font-family: 'Arial', sans-serif;"));

        MenuItem fontVerdana = new MenuItem("Verdana (Wide)");
        fontVerdana.setOnAction(e -> uiPane.setStyle("-fx-font-family: 'Verdana', sans-serif;"));

        MenuItem fontTimes = new MenuItem("Times New Roman (Classic)");
        fontTimes.setOnAction(e -> uiPane.setStyle("-fx-font-family: 'Times New Roman', serif;"));

        fontMenu.getItems().addAll(fontConsolas, fontArial, fontVerdana, fontTimes);

        viewMenu.getItems().addAll(eqItem, new SeparatorMenuItem(), themeMenu, fontMenu);

        // --- Help Menu ---
        Menu helpMenu = new Menu("Help");
        MenuItem aboutItem = new MenuItem("About Player");
        aboutItem.setOnAction(e -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("About");
            alert.setHeaderText("High-Res Audio Player");
            alert.setContentText("A custom JavaFX audio player with VLCJ integration, featuring 10-band EQ and ambient visualizers.");

            // Apply dark theme to alert dialog
            DialogPane dialogPane = alert.getDialogPane();
            dialogPane.setStyle("-fx-background-color: #1e1024;");
            dialogPane.lookupAll(".label").forEach(node -> node.setStyle("-fx-text-fill: white;"));

            alert.showAndWait();
        });
        helpMenu.getItems().add(aboutItem);

        menuBar.getMenus().addAll(fileMenu, viewMenu, helpMenu);
        uiPane.setTop(menuBar);

        // 3. Main Split Layout
        HBox mainLayout = new HBox(15);
        mainLayout.setPadding(new Insets(10, 25, 25, 25));
        mainLayout.setAlignment(Pos.CENTER);

        // --- LEFT PANE: Search & Visualizer ---
        VBox visualizerPane = new VBox(15);
        visualizerPane.getStyleClass().add("glass-panel");
        visualizerPane.setPadding(new Insets(20));
        visualizerPane.setPrefWidth(220);

        TextField searchField = new TextField();
        searchField.setPromptText("Search library...");
        searchField.setStyle("-fx-background-color: rgba(255,255,255,0.08); -fx-text-fill: white; -fx-prompt-text-fill: rgba(255,255,255,0.4); -fx-background-radius: 4px; -fx-border-color: rgba(255,255,255,0.1); -fx-border-radius: 4px;");

        Region leftSpacer = new Region();
        VBox.setVgrow(leftSpacer, Priority.ALWAYS);

        HBox bars = new HBox(8);
        bars.setAlignment(Pos.BOTTOM_CENTER);
        bars.setFillHeight(false);

        for (int i = 0; i < 12; i++) {
            Label bar = new Label();
            bar.setStyle("-fx-font-family: 'Consolas', monospace; -fx-text-fill: #ffffff; -fx-font-size: 16px; -fx-font-weight: bold;");
            bar.setMinHeight(180);
            bar.setAlignment(javafx.geometry.Pos.BOTTOM_CENTER);
            vizBars.add(bar);
            bars.getChildren().add(bar);
        }

        // --- Harmonic Amplitude Matrix (Replaces Random Timeline) ---
        vizTimeline = new Timeline(new KeyFrame(Duration.millis(50), e -> {
            if (activePlayer.mediaPlayer().status().isPlaying()) {
                long time = activePlayer.mediaPlayer().status().time();

                // Fetch live volume (defaulting to 0.8 if unable to read)
                float volume = 0.8f;
                if (activePlayer.mediaPlayer().audio().volume() != -1) {
                    volume = activePlayer.mediaPlayer().audio().volume() / 100f;
                }

                for (int i = 0; i < vizBars.size(); i++) {
                    Label bar = vizBars.get(i);

                    // Base frequency calculations using time and bar index
                    double wave1 = Math.sin((time * 0.005) + (i * 0.5));
                    double wave2 = Math.cos((time * 0.01) - (i * 0.3));
                    double wave3 = Math.sin((time * 0.02) + (i * 0.8));

                    // Combine waves for a chaotic but fluid FFT envelope
                    double combined = Math.abs(wave1 + wave2 + wave3) / 3.0;

                    // Apply a bell curve so center bars peak higher (like a true EQ)
                    double bellCurve = 1.0 - (Math.abs(i - 5.5) / 6.0);

                    // Calculate final height with a baseline minimum
                    double targetHeight = 10 + (combined * 240 * bellCurve * volume);

                    // Apply smoothing to mimic natural hardware latency
                    // 1. Define the gradient of your tower from top to bottom
                    String[] asciiLevels = {".", "-", "=", "+", "x"};
                    int maxBlocks = 8; // Maximum height in characters

                    // 2. Calculate how many blocks tall this specific frequency should be
                    int activeBlocks = (int) (targetHeight / 10.0); // Lower the 10.0 if the towers are too short!
                    activeBlocks = Math.max(0, Math.min(maxBlocks, activeBlocks));

                    // 3. Build the tower from top to bottom using newlines
                    StringBuilder tower = new StringBuilder();
                    for (int row = maxBlocks; row > 0; row--) {
                        if (row <= activeBlocks) {
                            // Draw the visible character for this height level
                            tower.append(asciiLevels[row - 1]).append("\n");
                        } else {
                            // Draw an invisible space so the UI doesn't jump up and down
                            tower.append(" \n");
                        }
                    }

                    // 4. Apply the multi-line string to the label
                    bar.setText(tower.toString());
                }
            }
        }));
        vizTimeline.setCycleCount(Animation.INDEFINITE);
        visualizerPane.getChildren().addAll(searchField, leftSpacer, bars);

        // --- RIGHT PANE: Main Player Deck ---
        VBox deckContainer = new VBox(25);
        deckContainer.getStyleClass().add("glass-panel");
        deckContainer.setPadding(new Insets(20));
        HBox.setHgrow(deckContainer, Priority.ALWAYS);

        // Top Telemetry Bar
        BorderPane telemetryBar = new BorderPane();

        statusLabel = new Label("[Stopped]");
        statusLabel.getStyleClass().add("telemetry-left");
        timeLabel = new Label("[0:00 / 0:00]");
        timeLabel.getStyleClass().add("telemetry-left");
        VBox topLeft = new VBox(3, statusLabel, timeLabel);

        trackTitleLabel = new Label("♥ 66 ~ Waiting for track ~ 99");
        trackTitleLabel.getStyleClass().add("telemetry-center-top");
        artistAlbumLabel = new Label("Unknown Artist - Unknown Album");
        artistAlbumLabel.getStyleClass().add("telemetry-center-bot");
        VBox topCenter = new VBox(3, trackTitleLabel, artistAlbumLabel);
        topCenter.setAlignment(Pos.CENTER);

        // EQ Button & Volume
        Button eqButton = new Button("EQ");
        eqButton.setStyle("-fx-background-color: transparent; -fx-cursor: hand; -fx-font-size: 16px; -fx-text-fill: #c084fc;");
        eqButton.setOnAction(e -> showEqualizerWindow());

        volLabel = new Label("Volume:");
        volLabel.getStyleClass().add("telemetry-right");
        volumeSlider = new Slider(0, 100, 80);
        volumeSlider.setPrefWidth(70);
        volumeSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            activePlayer.mediaPlayer().audio().setVolume(newVal.intValue());
        });

        HBox volBox = new HBox(10, eqButton, volLabel, volumeSlider);
        volBox.setAlignment(Pos.CENTER_RIGHT);

        telemetryBar.setLeft(topLeft);
        telemetryBar.setCenter(topCenter);
        telemetryBar.setRight(volBox);

        // Middle Split (Cover Art | Playlist)
        HBox coreSplit = new HBox(30);
        coreSplit.setAlignment(Pos.CENTER_LEFT);
        VBox.setVgrow(coreSplit, Priority.ALWAYS);

        coverRect = new Rectangle(280, 280);
        coverRect.setArcWidth(10);
        coverRect.setArcHeight(10);
        coverRect.setFill(Color.web("#111111"));
        coverRect.setEffect(new DropShadow(25, Color.BLACK));

        VBox playlistBox = new VBox(5);
        HBox.setHgrow(playlistBox, Priority.ALWAYS);

        Label headerLabel = new Label("Artist   Title");
        headerLabel.getStyleClass().add("telemetry-right");
        Separator headerLine = new Separator();
        headerLine.setStyle("-fx-opacity: 0.2;");

        // Search & Playlist Logic
        playlist = FXCollections.observableArrayList();
        filteredPlaylist = new FilteredList<>(playlist, p -> true);

        searchField.textProperty().addListener((observable, oldValue, newValue) -> {
            filteredPlaylist.setPredicate(track -> {
                if (newValue == null || newValue.isEmpty()) return true;
                String lowerCaseFilter = newValue.toLowerCase();
                return track.getTitle().toLowerCase().contains(lowerCaseFilter) ||
                        track.getArtist().toLowerCase().contains(lowerCaseFilter) ||
                        track.getAlbum().toLowerCase().contains(lowerCaseFilter);
            });
        });

        playlistView = new ListView<>(filteredPlaylist);
        VBox.setVgrow(playlistView, Priority.ALWAYS);

        playlistView.setCellFactory(lv -> new ListCell<Track>() {
            @Override
            protected void updateItem(Track track, boolean empty) {
                super.updateItem(track, empty);
                if (empty || track == null) {
                    setText(null);
                } else {
                    setText(track.getArtist() + " - " + track.getTitle());
                }
            }
        });

        playlistView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                Track selected = playlistView.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    currentFilePath = selected.getFile().getAbsolutePath();
                    playAudioFile(currentFilePath);
                }
            }
        });

        playlistBox.getChildren().addAll(headerLabel, headerLine, playlistView);

        VBox coverAndControls = new VBox(20);
        coverAndControls.setAlignment(Pos.CENTER);

        HBox controlButtons = new HBox(25);
        controlButtons.setAlignment(Pos.CENTER);

        String transparentStyle = "-fx-background-color: transparent; -fx-cursor: hand; -fx-font-size: 16px; -fx-text-fill: #ffffff;";

        Button shuffleButton = new Button(ICON_SHUFFLE);
        shuffleButton.getStyleClass().add("icon-button");
        shuffleButton.setStyle(transparentStyle);
        shuffleButton.setOnAction(e -> {
            isShuffle = !isShuffle;
            if (isShuffle) shuffleButton.setStyle(transparentStyle + "-fx-text-fill: #c084fc;");
            else shuffleButton.setStyle(transparentStyle);
        });

        Button repeatButton = new Button(ICON_REPEAT);
        repeatButton.getStyleClass().add("icon-button");
        repeatButton.setStyle(transparentStyle);
        repeatButton.setOnAction(e -> {
            isRepeat = !isRepeat;
            if (isRepeat) repeatButton.setStyle(transparentStyle + "-fx-text-fill: #c084fc;");
            else repeatButton.setStyle(transparentStyle);
        });

        playPauseButton = new Button(ICON_PLAY);
        playPauseButton.getStyleClass().add("icon-button");
        playPauseButton.setStyle(transparentStyle);
        playPauseButton.setOnAction(e -> togglePlayPause());

        Button stopButton = new Button(ICON_STOP);
        stopButton.getStyleClass().add("icon-button");
        stopButton.setStyle(transparentStyle);
        stopButton.setOnAction(e -> activePlayer.mediaPlayer().controls().stop());

        controlButtons.getChildren().addAll(shuffleButton, repeatButton, playPauseButton, stopButton);
        coverAndControls.getChildren().addAll(coverRect, controlButtons);

        coreSplit.getChildren().addAll(coverAndControls, playlistBox);

        timeSlider = new Slider(0, 100, 0);
        timeSlider.setOnMousePressed(e -> isUserSeeking = true);
        timeSlider.setOnMouseReleased(e -> {
            activePlayer.mediaPlayer().controls().setTime((long) timeSlider.getValue());
            isUserSeeking = false;
        });

        deckContainer.getChildren().addAll(telemetryBar, coreSplit, timeSlider);
        mainLayout.getChildren().addAll(visualizerPane, deckContainer);
        uiPane.setCenter(mainLayout);

        superRoot.getChildren().addAll(animatedBg, uiPane);
        setupMediaPlayerListeners();

        Scene scene = new Scene(superRoot, 1100, 650);

        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.SPACE) {
                if (!searchField.isFocused()) {
                    togglePlayPause();
                    event.consume();
                }
            }
        });

        try {
            scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/style.css")).toExternalForm());
        } catch (NullPointerException e) {
            System.err.println("Warning: Could not load style.css.");
        }

        primaryStage.setTitle("High-Res Audio Player");
        primaryStage.setScene(scene);

        // --- System Tray & Close Behavior ---
        primaryStage.setOnCloseRequest(e -> {
            playerA.release();
            playerB.release();
            globalFactory.release();

            try {
                GlobalScreen.unregisterNativeHook();
            } catch (NativeHookException ex) {
                ex.printStackTrace();
            }

            System.exit(0);
        });

        // Initialize global media keys
        setupGlobalHotkeys();

        primaryStage.show();

        // Auto-load last opened directory on startup
        String lastDirPath = prefs.get(LAST_DIR_KEY, null);
        if (lastDirPath != null) {
            File lastDir = new File(lastDirPath);
            if (lastDir.exists() && lastDir.isDirectory()) {
                scanDirectory(lastDir);
            }
        }
    }

    private void showEqualizerWindow() {
        if (eqStage != null) {
            if (eqStage.isShowing()) eqStage.requestFocus();
            else eqStage.show();
            return;
        }

        eqStage = new Stage();
        eqStage.setTitle("Equalizer");
        eqStage.initOwner(mainStage);

        VBox root = new VBox(20);
        root.setStyle("-fx-background-color: #1e1024; -fx-padding: 25;");

        Label title = new Label("Graphic Equalizer");
        title.setStyle("-fx-font-size: 16px; -fx-text-fill: #ffffff; -fx-font-weight: bold;");

        // Dynamic Presets Controls
        HBox presetControls = new HBox(10);
        presetControls.setAlignment(Pos.CENTER_LEFT);

        ComboBox<String> presetsCombo = new ComboBox<>();
        presetsCombo.setStyle("-fx-background-color: rgba(255,255,255,0.08); -fx-text-fill: white;");
        presetsCombo.setPromptText("Select a preset...");
        refreshPresets(presetsCombo, null);

        presetsCombo.setOnAction(e -> {
            String p = presetsCombo.getValue();
            if (p == null) return;

            if (globalFactory.equalizer().presets().contains(p)) {
                Equalizer presetEq = globalFactory.equalizer().newEqualizer(p);
                equalizer.setPreamp(presetEq.preamp());
                preampSlider.setValue(presetEq.preamp());
                for(int i = 0; i < 10; i++) {
                    equalizer.setAmp(i, presetEq.amp(i));
                    eqSliders.get(i).setValue(presetEq.amp(i));
                }
            } else {
                // Load Custom Preset from Preferences
                String data = prefs.get("EQ_" + p, null);
                if (data != null) {
                    String[] vals = data.split(",");
                    if (vals.length >= 11) {
                        float pre = Float.parseFloat(vals[0]);
                        equalizer.setPreamp(pre);
                        preampSlider.setValue(pre);
                        for(int i = 0; i < 10; i++) {
                            float amp = Float.parseFloat(vals[i+1]);
                            equalizer.setAmp(i, amp);
                            eqSliders.get(i).setValue(amp);
                        }
                    }
                }
            }
            activePlayer.mediaPlayer().audio().setEqualizer(equalizer);
        });

        Button saveBtn = new Button("Save");
        saveBtn.setStyle("-fx-background-color: rgba(255,255,255,0.1); -fx-text-fill: white; -fx-cursor: hand;");
        saveBtn.setOnAction(e -> {
            javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog("");
            dialog.setTitle("Save Custom EQ");
            dialog.setHeaderText("Name your custom profile:");
            dialog.initOwner(eqStage);
            dialog.getDialogPane().setStyle("-fx-background-color: #1e1024; -fx-border-color: rgba(255,255,255,0.1);");
            dialog.getDialogPane().lookupAll(".label").forEach(n -> n.setStyle("-fx-text-fill: white;"));

            dialog.showAndWait().ifPresent(name -> {
                if (!name.trim().isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    sb.append(equalizer.preamp()).append(",");
                    for (int i = 0; i < 10; i++) {
                        sb.append(equalizer.amp(i)).append(",");
                    }
                    prefs.put("EQ_" + name.trim(), sb.toString());
                    refreshPresets(presetsCombo, name.trim());
                }
            });
        });

        Button delBtn = new Button("Delete");
        delBtn.setStyle("-fx-background-color: rgba(255,50,50,0.3); -fx-text-fill: white; -fx-cursor: hand;");
        delBtn.setOnAction(e -> {
            String p = presetsCombo.getValue();
            if (p != null && !globalFactory.equalizer().presets().contains(p)) {
                prefs.remove("EQ_" + p);
                refreshPresets(presetsCombo, null);
            }
        });

        presetControls.getChildren().addAll(presetsCombo, saveBtn, delBtn);

        HBox bandsBox = new HBox(15);
        bandsBox.setAlignment(Pos.CENTER);

        preampSlider = new Slider(-20, 20, equalizer.preamp());
        preampSlider.setOrientation(javafx.geometry.Orientation.VERTICAL);
        preampSlider.setPrefHeight(150);
        preampSlider.valueProperty().addListener((obs, o, n) -> {
            equalizer.setPreamp(n.floatValue());
            activePlayer.mediaPlayer().audio().setEqualizer(equalizer);
        });

        Label preAmpLabel = new Label("Pre");
        preAmpLabel.getStyleClass().add("eq-label");
        VBox preAmpBox = new VBox(8, preampSlider, preAmpLabel);
        preAmpBox.setAlignment(Pos.CENTER);
        bandsBox.getChildren().add(preAmpBox);

        Separator sep = new Separator(javafx.geometry.Orientation.VERTICAL);
        sep.setStyle("-fx-opacity: 0.2;");
        bandsBox.getChildren().add(sep);

        String[] freqLabels = {"60", "170", "310", "600", "1K", "3K", "6K", "12K", "14K", "16K"};
        eqSliders.clear(); // Reset slider list on window rebuild

        for (int i = 0; i < 10; i++) {
            final int index = i;
            Slider slider = new Slider(-20, 20, equalizer.amp(i));
            slider.setOrientation(javafx.geometry.Orientation.VERTICAL);
            slider.setPrefHeight(150);
            slider.valueProperty().addListener((obs, o, n) -> {
                equalizer.setAmp(index, n.floatValue());
                activePlayer.mediaPlayer().audio().setEqualizer(equalizer);
            });
            eqSliders.add(slider);

            Label fLabel = new Label(freqLabels[i]);
            fLabel.getStyleClass().add("eq-label");
            VBox bandBox = new VBox(8, slider, fLabel);
            bandBox.setAlignment(Pos.CENTER);
            bandsBox.getChildren().add(bandBox);
        }

        root.getChildren().addAll(title, presetControls, bandsBox);

        Scene eqScene = new Scene(root);
        try {
            eqScene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/style.css")).toExternalForm());
        } catch (Exception e) {
            System.err.println("Style warning on EQ window");
        }
        eqStage.setScene(eqScene);
        eqStage.setResizable(false);
        eqStage.show();
    }

    private void openFileAndPlay() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select High-Res Audio File");
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Audio Files", "*.flac", "*.mp3", "*.wav", "*.m4a")
        );

        String lastDirPath = prefs.get(LAST_DIR_KEY, null);
        if (lastDirPath != null) {
            File lastDir = new File(lastDirPath);
            if (lastDir.exists() && lastDir.isDirectory()) fileChooser.setInitialDirectory(lastDir);
        }

        File selectedFile = fileChooser.showOpenDialog(mainStage);
        if (selectedFile != null) {
            prefs.put(LAST_DIR_KEY, selectedFile.getParent());
            currentFilePath = selectedFile.getAbsolutePath();
            playAudioFile(currentFilePath);
        }
    }

    private void openDirectory() {
        DirectoryChooser directoryChooser = new DirectoryChooser();
        directoryChooser.setTitle("Select Music Folder");

        String lastDirPath = prefs.get(LAST_DIR_KEY, null);
        if (lastDirPath != null) {
            File lastDir = new File(lastDirPath);
            if (lastDir.exists() && lastDir.isDirectory()) directoryChooser.setInitialDirectory(lastDir);
        }

        File selectedDirectory = directoryChooser.showDialog(mainStage);
        if (selectedDirectory != null) {
            prefs.put(LAST_DIR_KEY, selectedDirectory.getAbsolutePath());
            scanDirectory(selectedDirectory);
        }
    }

    private void scanDirectory(File directory) {
        statusLabel.setText("[Scanning]");
        new Thread(() -> {
            MediaPlayerFactory factory = new MediaPlayerFactory();
            List<Track> scannedTracks = new ArrayList<>();

            try (Stream<Path> paths = Files.walk(directory.toPath())) {
                paths.filter(Files::isRegularFile)
                        .filter(p -> p.toString().matches("(?i).*\\.(flac|mp3|wav|m4a)$"))
                        .forEach(p -> {
                            File f = p.toFile();
                            Media media = factory.media().newMedia(f.getAbsolutePath());
                            media.parsing().parse();

                            String title = media.meta().get(Meta.TITLE);
                            String artist = media.meta().get(Meta.ARTIST);
                            String album = media.meta().get(Meta.ALBUM);

                            String fileName = f.getName();
                            if (title == null || title.trim().isEmpty() || artist == null || artist.trim().isEmpty()) {
                                String cleanName = fileName.replaceAll("(?i)\\.(flac|mp3|wav|m4a)$", "");
                                String[] parts = cleanName.split(" - ");
                                if (parts.length >= 3) {
                                    artist = parts[1].trim();
                                    title = parts[2].trim();
                                } else if (parts.length == 2) {
                                    artist = parts[0].trim();
                                    title = parts[1].trim();
                                } else {
                                    title = cleanName;
                                    artist = "Unknown Artist";
                                }
                            }
                            if (album == null || album.trim().isEmpty()) album = "Unknown Album";

                            scannedTracks.add(new Track(f, title, artist, album, f.lastModified()));
                            media.release();
                        });

                Platform.runLater(() -> {
                    playlist.setAll(scannedTracks);
                    playlist.sort(Comparator.comparing(Track::getAlbum).thenComparing(Track::getTitle));
                    statusLabel.setText("[Ready]");
                });
            } catch (Exception ex) {
                ex.printStackTrace();
            } finally {
                factory.release();
            }
        }).start();
    }

    private void playAudioFile(String filePath) {
        isCrossfading = true;

        // Start the incoming track on the inactive player at zero volume
        nextPlayer.mediaPlayer().audio().setVolume(0);
        nextPlayer.mediaPlayer().media().startPaused(filePath);
        nextPlayer.mediaPlayer().controls().play();

        // Swap the active and next player designations
        AudioPlayerComponent fadingOutPlayer = activePlayer;
        activePlayer = nextPlayer;
        nextPlayer = fadingOutPlayer;

        // Execute the crossfade on a background thread to avoid freezing the UI
        new Thread(() -> {
            int steps = 50;
            int sleepTime = CROSSFADE_MS / steps;

            for (int i = 0; i <= steps; i++) {
                int volumeIn = (int) ((i / (double) steps) * 100);
                int volumeOut = (int) ((1.0 - (i / (double) steps)) * 100);

                activePlayer.mediaPlayer().audio().setVolume(volumeIn);

                // Only fade out the old player if it was actively playing a previous track
                if (nextPlayer.mediaPlayer().status().isPlaying()) {
                    nextPlayer.mediaPlayer().audio().setVolume(volumeOut);
                }

                try {
                    Thread.sleep(sleepTime);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }

            // Stop the old player completely once it has faded to 0
            nextPlayer.mediaPlayer().controls().stop();
            isCrossfading = false;
        }).start();

        // Update your UI components
        Platform.runLater(() -> {
            statusLabel.setText("[Playing]");
            playPauseButton.setText(ICON_PAUSE);
            vizTimeline.play();
        });
    }

    private void togglePlayPause() {
        if (activePlayer.mediaPlayer().status().isPlaying()) {
            activePlayer.mediaPlayer().controls().pause();
            statusLabel.setText("[Paused]");
            playPauseButton.setText(ICON_PLAY);
            vizTimeline.pause();
            for (Region bar : vizBars) {
                Timeline drop = new Timeline(new KeyFrame(Duration.millis(15), ev -> {
                    double h = bar.getPrefHeight();
                    if (h > 10) bar.setPrefHeight(Math.max(10, h - (h * 0.15)));
                }));
                drop.setCycleCount(20);
                drop.play();
            }
        } else if (currentFilePath != null) {
            activePlayer.mediaPlayer().controls().play();
            statusLabel.setText("[Playing]");
            playPauseButton.setText(ICON_PAUSE);
            vizTimeline.play();
        }
    }

    private String formatTime(long millis) {
        long totalSeconds = millis / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }

    private void setupMediaPlayerListeners() {
        MediaPlayerEventAdapter listener = new MediaPlayerEventAdapter() {
            @Override
            public void playing(MediaPlayer mediaPlayer) {
                Platform.runLater(() -> {
                    long duration = mediaPlayer.media().info().duration();
                    timeSlider.setMax(duration);
                    statusLabel.setText("[Playing]");
                    playPauseButton.setText(ICON_PAUSE);
                    vizTimeline.play();

                    // --- Audiophile Telemetry Extraction ---
                    currentTelemetry = "";
                    java.util.List<uk.co.caprica.vlcj.media.AudioTrackInfo> audioTracks = mediaPlayer.media().info().audioTracks();
                    if (audioTracks != null && !audioTracks.isEmpty()) {
                        uk.co.caprica.vlcj.media.AudioTrackInfo audioInfo = audioTracks.get(0);
                        int rate = audioInfo.rate();
                        int channels = audioInfo.channels();
                        String channelStr = (channels == 2) ? "Stereo" : (channels == 1 ? "Mono" : channels + " Ch");
                        String rateStr = (rate > 0) ? String.format("%.1f kHz", rate / 1000.0) : "Hi-Res";
                        currentTelemetry = " • " + rateStr + " / " + channelStr;
                    }

                    timeLabel.setText("[" + formatTime(mediaPlayer.status().time()) + " / " + formatTime(duration) + "]" + currentTelemetry);

                    String title = mediaPlayer.media().meta().get(Meta.TITLE);
                    String artist = mediaPlayer.media().meta().get(Meta.ARTIST);
                    String album = mediaPlayer.media().meta().get(Meta.ALBUM);

                    trackTitleLabel.setText("♥ 66 ~ " + (title != null ? title : "Unknown Track") + " ~ 99");
                    artistAlbumLabel.setText((artist != null ? artist : "Unknown Artist") + " - " + (album != null ? album : "Unknown Album"));

                    String artworkUrl = mediaPlayer.media().meta().get(Meta.ARTWORK_URL);
                    if (artworkUrl != null) {
                        try {
                            Image image = new Image(artworkUrl);
                            coverRect.setFill(new ImagePattern(image));
                            applyDynamicThemeFromImage(image);
                        } catch (Exception e) {
                            coverRect.setFill(Color.web("#111111"));
                        }
                    } else {
                        coverRect.setFill(Color.web("#111111"));
                    }
                });
            }

            @Override
            public void paused(MediaPlayer mediaPlayer) {
                Platform.runLater(() -> {
                    statusLabel.setText("[Paused]");
                    playPauseButton.setText(ICON_PLAY);
                    vizTimeline.pause();
                    for (Region bar : vizBars) bar.setPrefHeight(10);
                });
            }

            @Override
            public void timeChanged(MediaPlayer mediaPlayer, long newTime) {
                if (mediaPlayer != activePlayer.mediaPlayer()) return;
                Platform.runLater(() -> {
                    if (!isUserSeeking) timeSlider.setValue(newTime);
                    long duration = mediaPlayer.media().info().duration();
                    timeLabel.setText("[" + formatTime(newTime) + " / " + formatTime(duration) + "]" + currentTelemetry);
                });
                long length = mediaPlayer.status().length();
                if (length > 0 && (length - newTime) <= CROSSFADE_MS && !isCrossfading) {
                    Platform.runLater(() -> {
                        // TODO: Call whatever method your "Next" button uses!
                        // For example: skipToNextTrack();
                    });
                }
            }
            @Override
            public void finished(MediaPlayer mediaPlayer) {
                Platform.runLater(() -> {
                    if (isRepeat && currentFilePath != null) {
                        playAudioFile(currentFilePath);
                    } else if (isShuffle && !filteredPlaylist.isEmpty()) {
                        Track nextTrack = filteredPlaylist.get(random.nextInt(filteredPlaylist.size()));
                        currentFilePath = nextTrack.getFile().getAbsolutePath();
                        playAudioFile(currentFilePath);
                        playlistView.getSelectionModel().select(nextTrack);
                    } else {
                        statusLabel.setText("[Stopped]");
                        activePlayer.mediaPlayer().controls().stop();
                        playPauseButton.setText(ICON_PLAY);
                        timeSlider.setValue(0);
                        vizTimeline.pause();
                        StringBuilder emptyTower = new StringBuilder();
                        for(int i = 0; i < 8; i++) emptyTower.append(" \n");
                        String emptyText = emptyTower.toString();

                        for (Label bar : vizBars) bar.setText(emptyText);
                    }
                });
            }
        };
        playerA.mediaPlayer().events().addMediaPlayerEventListener(listener);
        playerB.mediaPlayer().events().addMediaPlayerEventListener(listener);
    }

    public static class Track {
        private final File file;
        private final String title, artist, album;
        private final long dateAdded;

        public Track(File file, String title, String artist, String album, long dateAdded) {
            this.file = file; this.title = title; this.artist = artist; this.album = album; this.dateAdded = dateAdded;
        }
        public File getFile() { return file; }
        public String getTitle() { return title; }
        public String getArtist() { return artist; }
        public String getAlbum() { return album; }
        public long getDateAdded() { return dateAdded; }
    }

    private void applyTheme(Rectangle bg, String c1, String c2, String c3) {
        bg.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.REFLECT,
                new Stop(0, Color.web(c1)),
                new Stop(0.4, Color.web(c2)),
                new Stop(1, Color.web(c3))
        ));
    }
    private void setupGlobalHotkeys() {
        // Disable JNativeHook's default verbose console logging
        Logger logger = Logger.getLogger(GlobalScreen.class.getPackage().getName());
        logger.setLevel(Level.WARNING);
        logger.setUseParentHandlers(false);

        try {
            GlobalScreen.registerNativeHook();
        } catch (NativeHookException ex) {
            System.err.println("Failed to register global hotkeys: " + ex.getMessage());
            return;
        }

        GlobalScreen.addNativeKeyListener(new NativeKeyListener() {
            @Override
            public void nativeKeyPressed(NativeKeyEvent e) {
                // JNativeHook runs on a background OS thread.
                // We MUST use Platform.runLater to update the JavaFX UI safely!
                Platform.runLater(() -> {
                    switch (e.getKeyCode()) {
                        case NativeKeyEvent.VC_MEDIA_PLAY:
                            togglePlayPause(); // Ensure this matches your actual play/pause method name
                            break;
                        case NativeKeyEvent.VC_MEDIA_NEXT:
                            // Call your next track method here
                            System.out.println("Next track triggered");
                            break;
                        case NativeKeyEvent.VC_MEDIA_PREVIOUS:
                            // Call your previous track method here
                            System.out.println("Previous track triggered");
                            break;
                    }
                });
            }
        });
    }

    private boolean trayInitialized = false;

    private void showTrayNotification() {
        if (!SystemTray.isSupported()) {
            playerA.release();
            playerB.release();
            globalFactory.release();
            Platform.exit();
            return;
        }

        if (trayInitialized) return;

        try {
            SystemTray tray = SystemTray.getSystemTray();
            java.awt.Image image = Toolkit.getDefaultToolkit().createImage(new byte[0]);

            // Explicitly use java.awt classes here
            java.awt.PopupMenu popup = new java.awt.PopupMenu();
            java.awt.MenuItem showItem = new java.awt.MenuItem("Open Player");
            showItem.addActionListener(e -> Platform.runLater(mainStage::show));

            java.awt.MenuItem exitItem = new java.awt.MenuItem("Quit");
            exitItem.addActionListener(e -> {
                playerA.release();
                playerB.release();
                globalFactory.release();
                try {
                    GlobalScreen.unregisterNativeHook();
                } catch (NativeHookException ex) {
                    ex.printStackTrace();
                }
                System.exit(0);
            });

            popup.add(showItem);
            popup.addSeparator();
            popup.add(exitItem);

            TrayIcon trayIcon = new TrayIcon(image, "High-Res Audio Player", popup);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> Platform.runLater(mainStage::show));

            tray.add(trayIcon);
            trayInitialized = true;
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }
    private void applyDynamicThemeFromImage(javafx.scene.image.Image albumArt) {
        if (albumArt == null || animatedBg == null) return;

        javafx.scene.image.PixelReader pixelReader = albumArt.getPixelReader();
        if (pixelReader == null) return;

        double r = 0, g = 0, b = 0;
        int width = (int) albumArt.getWidth();
        int height = (int) albumArt.getHeight();

        // Sample every 20th pixel to keep it lightning fast
        int stepX = Math.max(1, width / 20);
        int stepY = Math.max(1, height / 20);
        int count = 0;

        for (int x = 0; x < width; x += stepX) {
            for (int y = 0; y < height; y += stepY) {
                javafx.scene.paint.Color color = pixelReader.getColor(x, y);
                r += color.getRed();
                g += color.getGreen();
                b += color.getBlue();
                count++;
            }
        }

        // Calculate average color
        javafx.scene.paint.Color avgColor = javafx.scene.paint.Color.color(r / count, g / count, b / count);

        // Derive gradient palette (Base, Darker, Darkest)
        // We darken them so the glassmorphic text and UI remain readable
        String c1 = toHexString(avgColor.darker());
        String c2 = toHexString(avgColor.darker().darker());
        String c3 = "#0a0a0c"; // Deep anchor color to maintain contrast

        // Call your existing applyTheme method
        Platform.runLater(() -> applyTheme(animatedBg, c1, c2, c3));
    }

    private String toHexString(javafx.scene.paint.Color color) {
        return String.format("#%02X%02X%02X",
                (int) (color.getRed() * 255),
                (int) (color.getGreen() * 255),
                (int) (color.getBlue() * 255));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
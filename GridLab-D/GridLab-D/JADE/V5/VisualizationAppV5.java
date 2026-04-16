package demo;

import javafx.animation.AnimationTimer;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.VBox;
import javafx.stage.StageStyle;
import javafx.scene.control.ButtonBar;
import javafx.animation.FillTransition;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;

import org.locationtech.jts.geom.Coordinate;
import demo.MasterAgent.Edge;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.net.Socket;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Label;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.layout.Background;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.stage.Stage;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.ColorAdjust;
import javafx.scene.effect.GaussianBlur;
import javafx.util.Duration;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.shape.Rectangle;
import javafx.scene.paint.Color;
import javafx.util.Duration;
import javafx.scene.media.AudioClip;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;


import javafx.scene.effect.ColorAdjust;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.layout.Pane;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public class VisualizationApp extends Application {

	private static final int WIDTH = 1500;
    private static final int HEIGHT = 800;
    private static final int NODE_WIDTH = 100;
    private static final int NODE_HEIGHT = 100;
    private static final int PMU_AGENT_PORT = 6001; 
    private static final String MUSIC_FILE_PATH1 = "C:/Users/praje/Downloads/severe-warning-alarm-98704.wav";
    private static final String MUSIC_FILE_PATH2 = "C:/Users/praje/Downloads/cinematic-long-woosh-235815.wav";
    //private static final String MUSIC_FILE_PATH3 = "C:/Users/praje/Downloads/cinematic-long-woosh-235815.wav";

    private Pane mainPane;
    private List<VBox> nodes = new ArrayList<>();
    private Map<String, TextArea> nodeTextAreas = new HashMap<>();
    private Map<VBox, List<Arrow>> nodeEdges = new HashMap<>();
    private VBox verticalConsoleContainer;
    private TextArea rpa_data;
    private TextArea Grid_health;
    private BorderPane root;
    private Timeline blinking;
    private Rectangle overlay;
    
    private MasterAgent masterAgent; 
    private Map<Integer, Point2D> coordinatesMap = new HashMap<>();
    private List<Edge> edges = new ArrayList<>(); 
    
    private VBox faultTriggerNode;
    private static final Logger logger = MasterAgent.logger;

    @Override
    public void start(Stage primaryStage) {
    	
    	System.out.println("VisualizationApp Started!");
    	logger.info("VisualizationApp Started!");
    	
    	System.out.println("edges: " + edges);
    	logger.info("edges: " + edges);
    	
        root = new BorderPane();
        mainPane = new Pane();

        // Set the background color for the root pane
        root.setBackground(new Background(new BackgroundFill(Color.rgb(249, 255, 229), CornerRadii.EMPTY, Insets.EMPTY)));

//        VBox nodeContainer = new VBox();
//        nodeContainer.setSpacing(10);

        generateCoordinatesAndEdges(nodes, mainPane);
        mainPane.getChildren().addAll(nodes);

        VBox consoleContainer = createConsole();
        root.setCenter(mainPane);
        root.setBottom(consoleContainer);

        // Create the vertical console and set it to the right
        verticalConsoleContainer = createVerticalConsole();
        root.setRight(verticalConsoleContainer);

        // Create the scene and add the root pane
        Scene scene = new Scene(root, WIDTH, HEIGHT);
        primaryStage.setTitle("RAG-MAS CONTROLLING PANEL");
        primaryStage.setScene(scene);
        primaryStage.show();
    }
    
    public void setMasterAgent(MasterAgent masterAgent) {
        this.masterAgent = masterAgent;
    }
    
    public void setGraphData(Map<String, Coordinate> nodeCoordinates, List<Edge> finalEdges, int num_agents) {
        // Convert nodeCoordinates to Map<Integer, Point2D>
        // Convert nodeCoordinates to the required format
        for (Map.Entry<String, Coordinate> entry : nodeCoordinates.entrySet()) {
            String nodeName = entry.getKey();
            Coordinate coord = entry.getValue();
            int index = getIndexFromName(nodeName, num_agents);
            // Apply scaling and translation
            double x = coord.getX() * 50 + 30;  // Adjust these values as needed for your visualization
            double y = coord.getY() * 50;
            coordinatesMap.put(index, new Point2D(x, y));
        }

        // Convert finalEdges to the correct format
        System.out.print("finalEdges: " + finalEdges);
        logger.info("finalEdges: " + finalEdges);
        edges = new ArrayList<>();
        for (Edge edge : finalEdges) {
            int from = edge.getFrom() == num_agents + 1 ? 0 : edge.getFrom(); // Convert num_agents + 1 to 0
            int to = edge.getTo() == num_agents + 1 ? 0 : edge.getTo();     // Convert num_agents + 1 to 0
            edges.add(new Edge(from, to));
        }
    }

    // Helper method to get index from node name
    private int getIndexFromName(String nodeName, int num_agents) {
        if (nodeName.equals("MasterAgent")) {
            return 0; // MasterAgent is always at index 0
        } else {
            // Assuming node names are in the format NodeAgentX
            try {
                return Integer.parseInt(nodeName.replace("NodeAgent", ""));
            } catch (NumberFormatException e) {
                // Handle the case where node name is not formatted correctly
                e.printStackTrace();
                return -1; // or any error value you want to use
            }
        }
    }
    
    protected void receiveAndUpdateNodes(String receivedData) {
    	System.out.println("VIS: " + receivedData);
    	logger.info("VIS: " + receivedData);
        // Check if the data is for MasterAgent or NodeAgent
        if (receivedData.contains("Circuit Data")) {
            // MasterAgent data processing
            updateMasterAgentData(receivedData);
        } else if (receivedData.contains("Bus Data")) {
            // NodeAgent data processing
            updateNodeAgentData(receivedData);
        } else {
            System.out.println("Unknown data format received.");
            logger.severe("Unknown data format received.");
        }
    }

    private void updateMasterAgentData(String receivedData) {
    	
    	Platform.runLater(() -> {
        // Split the received data by timestamps
        String[] entries = receivedData.split("(?=Timestamp:)");

        // Retrieve the TextArea for the MasterAgent using the nodeTextAreas map
        TextArea masterTextArea = nodeTextAreas.get("S-ZMA");

        if (masterTextArea == null) {
            System.out.println("MasterAgent TextArea not found.");
            logger.severe("MasterAgent TextArea not found.");
            return;
        }

        // Process each timestamp entry individually
        for (String entry : entries) {
            // Clean up the entry by trimming unnecessary whitespace
            entry = entry.trim();
            if (entry.isEmpty()) {
                continue; // Skip any empty entries
            }

            // Update the text area of the MasterAgent
            masterTextArea.setText(entry);

        }
        
    	});
    }

    private void updateNodeAgentData(String receivedData) {
    	
    	Platform.runLater(() -> {
        System.out.println("VN: " + receivedData);

        // Extract the Bus ID
        String busIdLine = receivedData.lines().filter(line -> line.trim().startsWith("ID:")).findFirst().orElse(null);
        if (busIdLine == null) {
            System.out.println("Bus ID not found in the received data.");
            logger.severe("Bus ID not found in the received data.");
            return;
        }

        String busId = busIdLine.split(":")[1].trim();
        String nodeName = "RPA " + busId.replace("bus", ""); // Convert Bus ID to node name

        // Retrieve the TextArea for the corresponding Bus (NodeAgent) using the nodeTextAreas map
        TextArea nodeTextArea = nodeTextAreas.get(nodeName);

        if (nodeTextArea == null) {
            System.out.println("TextArea for " + nodeName + " not found.");
            logger.severe("TextArea for " + nodeName + " not found.");
            return;
        }

        // Update the text area of the NodeAgent
        nodeTextArea.setText(receivedData.trim());
        System.out.println("Data Updated for " + nodeName + "!");
        logger.info("Data Updated for " + nodeName + "!");
        
    	});
    }



    private void updateClock(Label clockLabel) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        String formattedDateTime = LocalDateTime.now().format(formatter);
        clockLabel.setText(formattedDateTime);
    }

    private void animateBackgroundColor(BorderPane root) {
        // Define the duration of the animation
        //Duration duration = Duration.seconds(7); // Total duration of the animation

        // Create a Timeline to animate the color change
       // Timeline timeline = new Timeline();

        // Define the steps for color transition (adjusting opacity)
        final long startNanoTime = System.nanoTime();
        final double durationSeconds = 7.0;

        new AnimationTimer() {
            @Override
            public void handle(long currentNanoTime) {
                // Calculate elapsed time in seconds
                double elapsedSeconds = (currentNanoTime - startNanoTime) / 1_000_000_000.0;
                double progress = Math.min(elapsedSeconds / durationSeconds, 1.0); // Progress from 0 to 1

                // Calculate the radius factor for the radial gradient (expands from center to edges)
                double radiusFactor = progress; // From 0 (center) to 1 (full background)

                // Create a radial gradient that simulates a smoke effect
                RadialGradient gradient = new RadialGradient(
                        0, 0, 0.5, 0.5, radiusFactor, true,
                        javafx.scene.paint.CycleMethod.NO_CYCLE,
                        new Stop(0, Color.color(1.0, 0.0, 0.0, 0.6)),  // Center: slightly transparent red
                        new Stop(0.3, Color.color(1.0, 0.0, 0.0, 0.3)), // Middle: more transparent
                        new Stop(0.6, Color.color(1.0, 0.0, 0.0, 0.15)), // Near edges: even more transparent
                        new Stop(1, Color.color(1.0, 0.0, 0.0, 0.0)) // Edges: fully transparent
                );

                // Update the background of the BorderPane with the expanding radial gradient
                root.setBackground(new Background(new BackgroundFill(gradient, CornerRadii.EMPTY, Insets.EMPTY)));

                // Stop the animation when it completes
                if (progress >= 1.0) {
                    stop();
                    
                }
            }
        }.start();
    }
    
    private void Rectification(BorderPane root) {
        // Animation parameters
        final long startNanoTime = System.nanoTime();
        final double durationSeconds = 7.0;

        new AnimationTimer() {
            @Override
            public void handle(long currentNanoTime) {
                // Calculate elapsed time in seconds
            	//new Thread(() -> playSound1(MUSIC_FILE_PATH2)).start();
                double elapsedSeconds = (currentNanoTime - startNanoTime) / 1_000_000_000.0;
                double progress = Math.min(elapsedSeconds / durationSeconds, 1.0); // Progress from 0 to 1

                // Calculate the radius factor for the radial gradient (collapsing from edges to center)
                double radiusFactor = 1.0 - progress; // From 1 (full background) to 0 (center)

                // Create a radial gradient that simulates a reverse smoke effect
                RadialGradient gradient = new RadialGradient(
                        0, 0, 0.5, 0.5, radiusFactor, true,
                        javafx.scene.paint.CycleMethod.NO_CYCLE,
                        new Stop(0, Color.color(1.0, 0.0, 0.0, 0.6)),  // Center: slightly transparent red
                        new Stop(0.3, Color.color(1.0, 0.0, 0.0, 0.3)), // Middle: more transparent
                        new Stop(0.6, Color.color(1.0, 0.0, 0.0, 0.15)), // Near edges: even more transparent
                        new Stop(1, Color.color(1.0, 0.0, 0.0, 0.0)) // Edges: fully transparent
                );

                // Update the background of the BorderPane with the collapsing radial gradient
                root.setBackground(new Background(new BackgroundFill(gradient, CornerRadii.EMPTY, Insets.EMPTY)));

                // Stop the animation when it completes
                if (progress >= 1.0) {
                    stop();
                    root.setBackground(new Background(new BackgroundFill(Color.rgb(249, 255, 229), CornerRadii.EMPTY, Insets.EMPTY)));
                }
            }
        }
        
        .start();
    }

    private VBox createConsole() {
        Label heading = new Label("📂 LOG FILE OUTPUT");
        heading.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-background-color: #333; -fx-text-fill: white; -fx-padding: 5; -fx-alignment: center-left;");

        TextArea consoleTextArea = new TextArea();
        consoleTextArea.setWrapText(true);
        consoleTextArea.setEditable(false);
        consoleTextArea.setPrefHeight(200);
        consoleTextArea.setMaxWidth(Double.MAX_VALUE);
        consoleTextArea.setStyle("-fx-background-color: red;" +
                "-fx-border-color: white;" +
                "-fx-border-width:9;" +
                "-fx-border-radius: 0;" +
                "-fx-background-radius: 0;");

        ScrollPane consoleScrollPane = new ScrollPane(consoleTextArea);
        consoleScrollPane.setPrefHeight(200);
        consoleScrollPane.setFitToWidth(true);

        VBox consoleContainer = new VBox();
        consoleContainer.setMaxWidth(Double.MAX_VALUE);
        consoleContainer.getChildren().addAll(heading, consoleScrollPane);

        // Start a background thread to read from the log file and update the console
        startLogFileReader(consoleTextArea);

        return consoleContainer;
    }
    
    private void startLogFileReader(TextArea consoleTextArea) {
        final int maxLines = 1000; // Limit the maximum lines in the console
        final int updateIntervalMillis = 100; // Update the UI every 100 milliseconds
        final StringBuilder logBuffer = new StringBuilder();

        // Create a background thread to read the log file
        Thread logReaderThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new FileReader(MasterAgent.logFilePath))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (logBuffer) {
                        logBuffer.append(line).append("\n");
                    }

                    // Update the UI at regular intervals
                    Thread.sleep(updateIntervalMillis);

                    Platform.runLater(() -> {
                        synchronized (logBuffer) {
                            consoleTextArea.appendText(logBuffer.toString());
                            logBuffer.setLength(0); // Clear the buffer
                        }

                        // Limit the size of the console log
                        if (consoleTextArea.getText().split("\n").length > maxLines) {
                            int excessLines = consoleTextArea.getText().split("\n").length - maxLines;
                            int endIdx = 0;
                            for (int i = 0; i < excessLines; i++) {
                                endIdx = consoleTextArea.getText().indexOf("\n", endIdx + 1);
                            }
                            consoleTextArea.deleteText(0, endIdx + 1);
                        }
                    });
                }
            } catch (IOException | InterruptedException e) {
                e.printStackTrace();
            }
        });

        logReaderThread.setDaemon(true);
        logReaderThread.start();
    }
    
    private VBox createVerticalConsole() {
    	
    	 // Create a label to display the date and time
        Label clockLabel = new Label();
        clockLabel.setStyle("-fx-font-size: 20px; -fx-text-fill: red; -fx-font-weight: bold;");

        // Create a container for the clock with background color
        HBox clockContainer = new HBox(clockLabel);
        clockContainer.setStyle("-fx-background-color: black; -fx-padding: 1px 10px; -fx-alignment: center-right;");
        HBox.setMargin(clockContainer, new Insets(20, 0, 20, 0));  // Adjust as needed

        // Ensure the clockContainer spans the entire width at the top
        // clockContainer.setMaxWidth(Double.MAX_VALUE);

        // Create a timeline to update the clock every second
        Timeline clock = new Timeline(new KeyFrame(Duration.ZERO, e -> updateClock(clockLabel)),
                new KeyFrame(Duration.seconds(1)));
        clock.setCycleCount(Timeline.INDEFINITE);
        clock.play();

        // Create a spacer to push the clockContainer to the right
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // Combine the clock and button in a single container
        HBox topContainer = new HBox(clockContainer, createControlButtons());
        topContainer.setMaxWidth(Double.MAX_VALUE);
    	
        // First console
        // First console heading
        Label heading1 = new Label("🔍 GRID HEALTH STATUS");
        heading1.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-background-color: #333; -fx-text-fill: white; -fx-padding: 5; -fx-alignment: center-left;");
        
        Grid_health = new TextArea();
        Grid_health.setWrapText(true);
        Grid_health.setEditable(false);
        Grid_health.setPrefWidth(150);
        Grid_health.setPrefHeight((HEIGHT - 1000) / 2);
        Grid_health.setStyle("-fx-background-color: red;" +
                "-fx-border-color: white;" +
                "-fx-border-width: 9;" +
                "-fx-border-radius: 0;" +
                "-fx-background-radius: 0;");
        
        updateGridHealth();

        ScrollPane verticalConsoleScrollPane1 = new ScrollPane(Grid_health);
        verticalConsoleScrollPane1.setPrefWidth(300);
        verticalConsoleScrollPane1.setPrefHeight((HEIGHT - 500) / 2);
        verticalConsoleScrollPane1.setFitToHeight(true);
        verticalConsoleScrollPane1.setFitToWidth(true);

        // Second console
     // Second console heading
        Label heading2 = new Label("🔍 RPA DATA");
        heading2.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-background-color: #333; -fx-text-fill: white; -fx-padding: 5; -fx-alignment: center-left;");
        
        rpa_data = new TextArea();
        rpa_data.setWrapText(true);
        rpa_data.setEditable(false);
        rpa_data.setPrefWidth(300);
        rpa_data.setPrefHeight((HEIGHT - 50) / 2);
        rpa_data.setStyle("-fx-background-color: blue;" +
                "-fx-border-color: white;" +
                "-fx-border-width: 9;" +
                "-fx-border-radius: 0;" +
                "-fx-background-radius: 0;");
        
     // Create the formatted text
        String formattedText = String.format(
            "Timestamp: None\n" +
            "  Bus Data:\n" +
            "    ID: %s\n" +
            "    Vₐ: None\n" +
            "    V₆: None\n" +
            "    V꜀: None\n" +
            "\n" +
            "  Connected Objects Data:\n" +
            "    Object Type: None\n" +
            "    ID: None\n" +
            "    Value: None",
            "None"
        );

        // Set the text to the TextArea
        rpa_data.setText(formattedText);

        ScrollPane verticalConsoleScrollPane2 = new ScrollPane(rpa_data);
        verticalConsoleScrollPane2.setPrefWidth(300);
        verticalConsoleScrollPane2.setPrefHeight((HEIGHT - 50) / 2);
        verticalConsoleScrollPane2.setFitToHeight(true);
        verticalConsoleScrollPane2.setFitToWidth(true);

        // Container for both consoles
        VBox verticalConsoleContainer = new VBox();
        verticalConsoleContainer.setPrefWidth(300);
        verticalConsoleContainer.setPrefHeight(HEIGHT - 100);

        // Add both consoles to the container
        verticalConsoleContainer.getChildren().addAll(topContainer, heading1, verticalConsoleScrollPane1, heading2, verticalConsoleScrollPane2);

        return verticalConsoleContainer;
    }
    
    public HBox createControlButtons() {
        // Create a Label that acts as a button with the Start symbol
        Label toggleLabel = new Label("⏵"); // Start symbol
        toggleLabel.setStyle("-fx-font-size: 40px; -fx-cursor: hand; -fx-text-fill: green;");

        // Create a transparent rectangle for the hover effect
        Rectangle hoverBox = new Rectangle(55, 55);
        hoverBox.setFill(Color.TRANSPARENT);
        hoverBox.setStroke(Color.TRANSPARENT);

        // Create a StackPane to hold both the label and the hover box
        StackPane stackPane = new StackPane(hoverBox, toggleLabel);

        // Define the Label's click action for Start/Pause toggle
        toggleLabel.setOnMouseClicked(e -> {
            if (toggleLabel.getText().equals("⏵")) { // If currently showing Start symbol
                toggleLabel.setText("⏸"); // Change to Pause symbol
                toggleLabel.setStyle("-fx-font-size: 40px; -fx-cursor: hand; -fx-text-fill: red;");
                
                masterAgent.triggerControlPause();
                System.out.println("Simulation Paused"); // Simulate starting
                logger.info("Simulation Paused");
                
                String message = "The OpenDSS Simulation has been paused by the user.\n\n" +
                        "Click the START BUTTON to resume.";

		       // Show the formatted alert
		       showAlert("Simulation Control", message);

            } else { // If currently showing Pause symbol
                toggleLabel.setText("⏵"); // Change back to Start symbol
                toggleLabel.setStyle("-fx-font-size: 40px; -fx-cursor: hand; -fx-text-fill: green;");
                
                masterAgent.triggerControlPause();
                System.out.println("Simulation Started"); // Simulate pausing
                logger.info("Simulation Started");
            }
        });

        // Add hover effect
        stackPane.setOnMouseEntered(e -> {
            hoverBox.setFill(Color.rgb(200, 200, 200, 0.5)); // Light grey with 20% opacity
            hoverBox.setStroke(Color.rgb(150, 150, 150, 0.5)); // Slightly darker border with 50% opacity
        });

        stackPane.setOnMouseExited(e -> {
            hoverBox.setFill(Color.TRANSPARENT);
            hoverBox.setStroke(Color.TRANSPARENT);
        });

        // Create a Tooltip to show on hover
        Tooltip tooltip = new Tooltip("Click to Start/Pause the simulation");
        Tooltip.install(stackPane, tooltip);

        // Create an HBox to hold the stackPane and align it to the top right
        HBox containerBox = new HBox(stackPane);
        containerBox.setAlignment(Pos.TOP_RIGHT);
        containerBox.setPadding(new Insets(10));

        return containerBox;
    }
    

    private void generateCoordinatesAndEdges(List<VBox> nodes, Pane pane) {
        for (int i = 0; i < coordinatesMap.size(); i++) {
            Point2D coord = coordinatesMap.get(i);
            String nodeName = (i == 0) ? "S-ZMA" : "RPA " + i;

            // Create the heading label
            Label heading = new Label(nodeName);
            heading.setStyle("-fx-font-weight: bold; -fx-font-size: 16px; -fx-alignment: center;");
            heading.setMaxWidth(Double.MAX_VALUE); // Allow heading to stretch

            // Create the text area
            TextArea textArea = new TextArea();
            textArea.setWrapText(true);
            textArea.setPrefSize(NODE_WIDTH + 150, NODE_HEIGHT + 30);
            textArea.setStyle("-fx-background-color: white;" +
                    "-fx-border-color: lightgrey;" +
                    "-fx-border-radius: 15;" +  // Rounded border
                    "-fx-background-radius: 10;");

            // Store the text area in the map for easy access
            nodeTextAreas.put(nodeName, textArea);

            // Create the scroll pane for the text area
            ScrollPane scrollPane = new ScrollPane(textArea);
            scrollPane.setPrefSize(NODE_WIDTH + 150, NODE_HEIGHT + 30);
            scrollPane.setStyle("-fx-background-color: white;" +
                    "-fx-border-color: lightgrey;" +
                    "-fx-border-radius: 15;" +  // Rounded border
                    "-fx-background-radius: 10;"); // Rounded background
            
         // Set the horizontal scroll position to 0 (far left)
            scrollPane.hvalueProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal.doubleValue() != 0.0) { // Extract the double value from newVal
                    scrollPane.setHvalue(0.0); // Set the scroll value to 0.0
                }
            });


            // Create the VBox container for the node
            VBox nodeContainer = new VBox();
            nodeContainer.setPadding(new Insets(2));
            nodeContainer.setLayoutX(coord.getX());
            nodeContainer.setLayoutY(coord.getY() - 70);

            // Assign unique identifier
            String nodeIdentifier = (i == 0) ? "S-ZMA" : "Bus" + i;
            NodeData nodeData = new NodeData(nodeIdentifier); // Create NodeData with node identifier
            nodeContainer.setUserData(nodeData);

            boolean isBusNode = i != 0;
            nodeContainer.setStyle(
                "-fx-background-color: " + (isBusNode ? "lightgreen;" : "white;") +
                "-fx-border-color: lightgrey;" +
                "-fx-border-width: 2;" +
                "-fx-border-radius: 15;" +
                "-fx-background-radius: 15;"
            );

            // Create the formatted text
            String formattedText = String.format(
                "Timestamp: None\n" +
                "  Bus Data:\n" +
                "    ID: %s\n" +
                "    Vₐ: None\n" +
                "    V₆: None\n" +
                "    V꜀: None\n" +
                "\n" +
                "  Connected Objects Data:\n" +
                "    Object Type: None\n" +
                "    ID: None\n" +
                "    Value: None",
                nodeIdentifier
            );

            // Set the text to the TextArea
            textArea.setText(formattedText);

            // Add heading and scroll pane to the node container
            nodeContainer.getChildren().addAll(heading, scrollPane);

            // Apply rounded border
            applyRoundedBorder1(nodeContainer);

            // Initialize edges list for this node
            nodeEdges.put(nodeContainer, new ArrayList<>());

            Platform.runLater(() -> {
                // Handle mouse press for dragging and right-click
                nodeContainer.setOnMousePressed(event -> {
                    if (event.getButton() == MouseButton.PRIMARY) {
                        NodeData data = (NodeData) nodeContainer.getUserData();
                        data.setDragAnchor(new Point2D(event.getX(), event.getY()));
                    } else if (event.getButton() == MouseButton.SECONDARY) {
                        if (isBusNode) {
                            handleNodeRightClickForRPA(nodeContainer);
                        } else {
                            handleNodeRightClickForS_ZMA(nodeContainer);
                        }
                    }
                });
            });

            // Handle mouse drag for moving the node
            nodeContainer.setOnMouseDragged(event -> {
                if (event.getButton() == MouseButton.PRIMARY) {
                    NodeData data = (NodeData) nodeContainer.getUserData();
                    Point2D dragAnchor = data.getDragAnchor();

                    if (dragAnchor != null) {
                        double offsetX = event.getX() - dragAnchor.getX();
                        double offsetY = event.getY() - dragAnchor.getY();
                        nodeContainer.setLayoutX(nodeContainer.getLayoutX() + offsetX);
                        nodeContainer.setLayoutY(nodeContainer.getLayoutY() + offsetY);

                        updateEdges();
                    }
                }
            });

            // Handle mouse enter to scale up the node and update console
            nodeContainer.setOnMouseEntered(event -> {
                nodeContainer.setScaleX(1.2);
                nodeContainer.setScaleY(1.2);
                nodeContainer.setStyle(
                    "-fx-background-color: yellow;" +
                    "-fx-border-color: black;" +
                    "-fx-border-width: 2;" +
                    "-fx-border-radius: 15;" +
                    "-fx-background-radius: 10;"
                );
                updateVerticalConsole(nodeName, textArea.getText());
            });
            
         // Add a listener to the text property of textArea to update the console whenever the text changes
            textArea.textProperty().addListener((observable, oldValue, newValue) -> {
                // Check if the mouse is still hovering over the nodeContainer
                if (nodeContainer.isHover()) {
                    updateVerticalConsole(nodeName, newValue);
                }
            });

            // Handle mouse exit to scale down the node
            nodeContainer.setOnMouseExited(event -> {
                nodeContainer.setScaleX(1.0);
                nodeContainer.setScaleY(1.0);
                nodeContainer.setStyle(
                    "-fx-background-color: lightgreen;" +
                    "-fx-border-color: black;" +
                    "-fx-border-width: 4;" +
                    "-fx-border-radius: 15;" +
                    "-fx-background-radius: 10;"
                );
            });

            // Add the node container to the list of nodes
            nodes.add(nodeContainer);
        }

        // Create edges between nodes
        for (Edge edge : edges) {
            VBox startNode = nodes.get(edge.from);
            VBox endNode = nodes.get(edge.to);

            Arrow arrow = createArrow(pane, startNode, endNode);

            nodeEdges.get(startNode).add(arrow);
            nodeEdges.get(endNode).add(arrow);
        }

        System.out.println("NT: " + nodeTextAreas);
        logger.info("NT: " + nodeTextAreas);
    }
    

    private void updateEdges() {
        for (VBox node : nodeEdges.keySet()) {
            for (Arrow arrow : nodeEdges.get(node)) {
                arrow.updatePosition();
            }
        }
    }

    private Arrow createArrow(Pane pane, VBox startNode, VBox endNode) {
        Point2D startPoint = getEdgePoint(startNode, endNode);
        Point2D endPoint = getEdgePoint(endNode, startNode);

        Line line = new Line(startPoint.getX(), startPoint.getY(), endPoint.getX(), endPoint.getY());
        line.setStrokeWidth(2);
        line.setStroke(Color.BLACK);

        double angle = Math.atan2(endPoint.getY() - startPoint.getY(), endPoint.getX() - startPoint.getX());

        // Increase arrow size by adjusting length and width
        double arrowLength = 20; // Larger arrow length
        double arrowWidth = 14;  // Larger arrow width

        Point2D arrowPoint1 = new Point2D(
            endPoint.getX() - arrowLength * Math.cos(angle - Math.PI / 6),
            endPoint.getY() - arrowLength * Math.sin(angle - Math.PI / 6)
        );

        Point2D arrowPoint2 = new Point2D(
            endPoint.getX() - arrowLength * Math.cos(angle + Math.PI / 6),
            endPoint.getY() - arrowLength * Math.sin(angle + Math.PI / 6)
        );

        Polygon arrowHead = new Polygon();
        arrowHead.getPoints().addAll(
            endPoint.getX(), endPoint.getY(),
            arrowPoint1.getX(), arrowPoint1.getY(),
            arrowPoint2.getX(), arrowPoint2.getY()
        );
        arrowHead.setFill(Color.RED);

        pane.getChildren().addAll(line, arrowHead);

        Arrow arrow = new Arrow(line, arrowHead, startNode, endNode);
        return arrow;
    }


    private static Point2D getEdgePoint(VBox node, VBox otherNode) {
        double nodeCenterX = node.getLayoutX() + NODE_WIDTH / 2;
        double nodeCenterY = node.getLayoutY() + NODE_HEIGHT / 2;

        double otherCenterX = otherNode.getLayoutX() + NODE_WIDTH / 2;
        double otherCenterY = otherNode.getLayoutY() + NODE_HEIGHT / 2;

        double deltaX = otherCenterX - nodeCenterX;
        double deltaY = otherCenterY - nodeCenterY;
        double distance = Math.sqrt(deltaX * deltaX + deltaY * deltaY);

        double unitX = deltaX / distance;
        double unitY = deltaY / distance;

        double edgeX = nodeCenterX + unitX * (NODE_WIDTH / 2);
        double edgeY = nodeCenterY + unitY * (NODE_HEIGHT / 2);

        return new Point2D(edgeX, edgeY);
    }

    private static class Arrow {
        Line line;
        Polygon arrowHead;
        VBox startNode;
        VBox endNode;

        Arrow(Line line, Polygon arrowHead, VBox startNode, VBox endNode) {
            this.line = line;
            this.arrowHead = arrowHead;
            this.startNode = startNode;
            this.endNode = endNode;
        }

        void updatePosition() {
            Point2D startPoint = getEdgePoint(startNode, endNode);
            Point2D endPoint = getEdgePoint(endNode, startNode);

            line.setStartX(startPoint.getX());
            line.setStartY(startPoint.getY());
            line.setEndX(endPoint.getX());
            line.setEndY(endPoint.getY());

            double angle = Math.atan2(endPoint.getY() - startPoint.getY(), endPoint.getX() - startPoint.getX());

            double arrowLength = 17; // Larger arrow length
            //double arrowWidth = 14;  // Larger arrow width

            // Recalculate the arrow points
            Point2D arrowPoint1 = new Point2D(
                endPoint.getX() - arrowLength * Math.cos(angle - Math.PI / 6),
                endPoint.getY() - arrowLength * Math.sin(angle - Math.PI / 6)
            );

            Point2D arrowPoint2 = new Point2D(
                endPoint.getX() - arrowLength * Math.cos(angle + Math.PI / 6),
                endPoint.getY() - arrowLength * Math.sin(angle + Math.PI / 6)
            );

            // Update the arrow head
            arrowHead.getPoints().setAll(
                endPoint.getX(), endPoint.getY(),
                arrowPoint1.getX(), arrowPoint1.getY(),
                arrowPoint2.getX(), arrowPoint2.getY()
            );
        }
    }

    private void updateVerticalConsole(String nodeName, String nodeData) {
        if (rpa_data != null) {
        	rpa_data.setText("Node: " + nodeName + "\nData:\n" + nodeData);
        }
    }
    

    private void handleNodeRightClickForS_ZMA(VBox node) {
    	
        // Create a new Dialog
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("⚙ RPA Scenario");  // Adding an icon to the title

        // Customize the dialog's width, height, and overall style
        dialog.getDialogPane().setMinWidth(50);
        dialog.getDialogPane().setMinHeight(150);
        dialog.getDialogPane().setStyle("-fx-background-color: #F0F8FF; " +  // Light blue background
                                       "-fx-border-color: #2F4F4F; " +        // Dark teal border color
                                       "-fx-border-width: 2;");              // Border width

        // Customizing dialog header with styled label
        Label headerLabel = new Label("🚀 Grid Stabilty scenario");
        headerLabel.setFont(new Font("Arial", 18));  // Set font size and style
        headerLabel.setTextFill(Color.DARKBLUE);  // Set header text color
        dialog.setGraphic(headerLabel);  // Set styled header as graphic

        // Add OK and Cancel buttons
        ButtonType okButtonType = new ButtonType("OK", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okButtonType, ButtonType.CANCEL);

        // Create a ComboBox for fault selection with a prompt
        ComboBox<String> comboBox = new ComboBox<>();
        comboBox.getItems().addAll("Under-Voltage", "Over-Voltage", "Under-Frequency", "Over-Frequency", "Reactive-Over-Load", "Under-Load", "Over-Load","Rectify");
        comboBox.setPromptText("🔍 Select a Stability Scenario");

        // Customize ComboBox cells to add icons, colors, or other styles
        comboBox.setCellFactory(param -> new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setFont(new Font("Verdana", 14));  // Set font size for combo box items

                    // Add icons or symbols based on item
                    switch (item) {
                    case "Under-Voltage":
                        setStyle("-fx-text-fill: blue;");
                        setGraphic(new Label("\u26A0")); // Warning symbol
                        break;
                    case "Over-Voltage":
                        setStyle("-fx-text-fill: red;");
                        setGraphic(new Label("\u26D4")); // Prohibition symbol
                        break;
                    case "Under-Frequency":
                        setStyle("-fx-text-fill: green;");
                        setGraphic(new Label("\u2705")); // Checkmark symbol
                        break;
                    case "Over-Frequency":
                        setStyle("-fx-text-fill: orange;");
                        setGraphic(new Label("\uD83D\uDCA3")); // Bomb symbol
                        break;
                    case "Reactive-Over-Load":
                        setStyle("-fx-text-fill: purple;");
                        setGraphic(new Label("\u26A1")); // Lightning bolt symbol
                        break;
                    case "Under-Load":
                        setStyle("-fx-text-fill: teal;");
                        setGraphic(new Label("\uD83D\uDD28")); // Hammer symbol
                        break;
                    case "Over-Load":
                        setStyle("-fx-text-fill: brown;");
                        setGraphic(new Label("\uD83D\uDEA8")); // Police car light symbol
                        break;
                    case "rectify":
                    	setStyle("-fx-text-fill: purple;");
                        setGraphic(new Label("\uD83D\uDCCB")); // Police car light symbol
                        break;
                    default:
                        setStyle("-fx-text-fill: black;");
                        setGraphic(null);
                }

                }
            }
        });

        // Set default cell factory for selected item to show styled text/icon
        comboBox.setButtonCell(comboBox.getCellFactory().call(null));

        // Add ComboBox to a styled VBox container
        VBox content = new VBox(10);  // VBox with 10 px spacing
        content.setPadding(new Insets(15, 20, 10, 20));  // Padding around VBox
        content.getChildren().addAll(new Label("Select fault to trigger:"), comboBox);
        dialog.getDialogPane().setContent(content);  // Set VBox as dialog content
        
     // Handle OK button action
        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == okButtonType) {
                return comboBox.getValue();
            }
            return null;
        });

        Platform.runLater(() -> {
            // Check if a fault has already been triggered
            if (!"None".equals(masterAgent.fault_added)) {
                // Show alert with fault details
                String faultDetails = String.format(
                    "  Fault Type = %s\n  Fault Triggered = %s\n  Fault Object = %s\n  Fault Time = %s",
                    masterAgent.fault_type,
                    masterAgent.fault_added,
                    masterAgent.fault_object,
                    masterAgent.fault_time
                );
                showAlert("Fault Control", "Fault Already Triggered\n" + faultDetails);
            } else {
                // Show dialog and handle the selected option
                dialog.showAndWait().ifPresent(selectedOption -> {
                    if (selectedOption != null) {
                        NodeData data = (NodeData) node.getUserData();
                        String nodeId = data.getNodeId(); // Retrieve the node's identifier
                        System.out.println("DEBUG: " + nodeId);
                        
                        masterAgent.fault_time = masterAgent.getCurrentTimestamp();
                        masterAgent.triggerFault(selectedOption, nodeId, masterAgent.fault_time);
                        animateBackgroundColor(root);
//                    	new Thread(() -> playSound1(MUSIC_FILE_PATH2)).start();
                        showAlert("Fault Control", selectedOption + " Fault Triggered");
                        
                        masterAgent.fault_type = "Unstability";
                        masterAgent.fault_added = selectedOption;
                        masterAgent.fault_object = nodeId;

                        // Call updateGridHealth after triggering the fault
                        updateGridHealth();
                        
                        System.out.println(nodeId + " pressed " + selectedOption);
                        logger.info(nodeId + " pressed " + selectedOption);
                    }
                });
            }
        });
        
    }


    private void handleNodeRightClickForRPA(VBox node) {
    	
        // Create a new Dialog
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("⚙ RPA Faults");  // Adding an icon to the title

        // Customize the dialog's width, height, and overall style
        dialog.getDialogPane().setMinWidth(50);
        dialog.getDialogPane().setMinHeight(150);
        dialog.getDialogPane().setStyle("-fx-background-color: #F0F8FF; " +  // Light blue background
                                       "-fx-border-color: #2F4F4F; " +        // Dark teal border color
                                       "-fx-border-width: 2;");              // Border width

        // Customizing dialog header with styled label
        Label headerLabel = new Label("🚀 Fault Control");
        headerLabel.setFont(new Font("Arial", 18));  // Set font size and style
        headerLabel.setTextFill(Color.DARKBLUE);  // Set header text color
        dialog.setGraphic(headerLabel);  // Set styled header as graphic

        // Add OK and Cancel buttons
        ButtonType okButtonType = new ButtonType("OK", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okButtonType, ButtonType.CANCEL);

        // Create a ComboBox for fault selection with a prompt
        ComboBox<String> comboBox = new ComboBox<>();
        comboBox.getItems().addAll("SLG", "DLG", "TLG", "LL", "LLL", "OC");
        comboBox.setPromptText("🔍 Select a Fault Type");

        // Customize ComboBox cells to add icons, colors, or other styles
        comboBox.setCellFactory(param -> new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setFont(new Font("Verdana", 14));  // Set font size for combo box items

                    // Add icons or symbols based on item
                    switch (item) {
                        case "SLG":
                            setStyle("-fx-text-fill: blue;");
                            setGraphic(new Label("\u26A0")); // Warning symbol
                            break;
                        case "LLL":
                            setStyle("-fx-text-fill: red;");
                            setGraphic(new Label("\u26D4")); // Prohibition symbol
                            break;
                        case "DLG":
                            setStyle("-fx-text-fill: green;");
                            setGraphic(new Label("\u2705")); // Checkmark symbol
                            break;
                        case "TLG":
                            setStyle("-fx-text-fill: orange;");
                            setGraphic(new Label("\uD83D\uDCA3")); // Bomb symbol
                            break;
                        case "LL":
                            setStyle("-fx-text-fill: purple;");
                            setGraphic(new Label("\u26A1")); // Lightning bolt symbol
                            break;
                        case "OC":
                            setStyle("-fx-text-fill: brown;");
                            setGraphic(new Label("\uD83D\uDEA8")); // Police car light symbol
                            break;
                        default:
                            setStyle("-fx-text-fill: black;");
                            setGraphic(null);
                    }
                }
            }
        });

        // Set default cell factory for selected item to show styled text/icon
        comboBox.setButtonCell(comboBox.getCellFactory().call(null));

        // Add ComboBox to a styled VBox container
        VBox content = new VBox(10);  // VBox with 10 px spacing
        content.setPadding(new Insets(15, 20, 10, 20));  // Padding around VBox
        content.getChildren().addAll(new Label("Select fault to trigger:"), comboBox);
        dialog.getDialogPane().setContent(content);  // Set VBox as dialog content

     // Handle OK button action
        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == okButtonType) {
                return comboBox.getValue();
            }
            return null;
        });
        
     // Handle OK button action
        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == okButtonType) {
                return comboBox.getValue();
            }
            return null;
        });

        Platform.runLater(() -> {
            // Check if a fault has already been triggered
            if (!"None".equals(masterAgent.fault_added)) {
                // Show alert with fault details
                String faultDetails = String.format(
                    "  Fault Type = %s\n  Fault Triggered = %s\n  Fault Object = %s\n  Fault Time = %s",
                    masterAgent.fault_type,
                    masterAgent.fault_added,
                    masterAgent.fault_object,
                    masterAgent.fault_time
                );
                showAlert("Fault Control", "Fault Already Triggered\n" + faultDetails);
            } else {
                // Show dialog and handle the selected option
                dialog.showAndWait().ifPresent(selectedOption -> {
                    if (selectedOption != null) {
                        NodeData data = (NodeData) node.getUserData();
                        String nodeId = data.getNodeId(); // Retrieve the node's identifier
                        System.out.println("DEBUG: " + nodeId);
                        
                        masterAgent.fault_time = masterAgent.getCurrentTimestamp();
                        masterAgent.triggerFault(selectedOption, nodeId, masterAgent.fault_time);
                        applyVignetteAndBlinkingEffects(node);
//                        new Thread(() -> playSound1(MUSIC_FILE_PATH1)).start();
                        showAlert("Fault Control", selectedOption + " Fault Triggered");
                        
                        masterAgent.fault_type = "Line Fault";
                        masterAgent.fault_added = selectedOption;
                        masterAgent.fault_object = nodeId;
                        
                     // Store the node that triggered the fault
                        faultTriggerNode = node;

                        // Call updateGridHealth after triggering the fault
                        updateGridHealth();
                        
                        System.out.println(nodeId + " pressed " + selectedOption);
                        logger.info(nodeId + " pressed " + selectedOption);
                    }
                });
            }
        });
        
    }

        // Function to update grid health
        private void updateGridHealth() {
            
            String gridHealthText = String.format(
                "Fault Type = %s\nFault  = %s\nFault Object = %s\nTimestamp = %s",
                masterAgent.fault_type,
                masterAgent.fault_added,
                masterAgent.fault_object,
                masterAgent.fault_time
            );
            
            Grid_health.setText(gridHealthText);
        }
    
     // Method to show an alert with given title and message
        protected void showAlert(String title, String message) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle(title);
            alert.setHeaderText(null);
            alert.setContentText(message);
            alert.showAndWait();
        }

    

    private void applyVignetteAndBlinkingEffects(VBox nodeBox) {
        Platform.runLater(() -> {
            // Apply vignette effect
            Rectangle overlay = new Rectangle(WIDTH+50, HEIGHT+200);
            overlay.setFill(Color.RED);
            overlay.setOpacity(0.5);
            mainPane.getChildren().add(overlay);

            // Create heartbeat effect
            Timeline heartbeat = new Timeline(
                new KeyFrame(Duration.ZERO, e -> overlay.setOpacity(0.5)),
                new KeyFrame(Duration.millis(100), e -> overlay.setOpacity(0.3)),
                new KeyFrame(Duration.millis(200), e -> overlay.setOpacity(0.5)),
                new KeyFrame(Duration.millis(300), e -> overlay.setOpacity(0.3)),
                new KeyFrame(Duration.millis(400), e -> overlay.setOpacity(0.5))
            );
            heartbeat.setCycleCount(Timeline.INDEFINITE);
            heartbeat.play();

            // Create the blinking effect
            blinking = new Timeline(
                new KeyFrame(Duration.ZERO, e -> nodeBox.setStyle("-fx-background-color: red;" +
                        "-fx-border-color: black;" +
                        "-fx-border-width: 5;" +
                        "-fx-border-radius: 15;" +
                        "-fx-background-radius: 15;")),
                new KeyFrame(Duration.millis(500), e -> nodeBox.setStyle("-fx-background-color: lightgreen;" +
                        "-fx-border-color: black;" +
                        "-fx-border-width: 5;" +
                        "-fx-border-radius: 15;" +
                        "-fx-background-radius: 15;"))
            );
            blinking.setCycleCount(Timeline.INDEFINITE);
            blinking.play();

            // Stop effects after a delay
            PauseTransition pause = new PauseTransition(Duration.seconds(7));
            pause.setOnFinished(e -> {
                heartbeat.stop();
                //blinking.stop();
                mainPane.getChildren().remove(overlay);
                nodeBox.setStyle("-fx-background-color: lightgreen;");  
            });
            pause.play();
        });
    }
    
    protected void rectify_line_fault() {
    	System.out.println("rectify_line_fault");
    	
        if (faultTriggerNode != null) {
            blinking.stop();
            mainPane.getChildren().remove(overlay);
            faultTriggerNode.setStyle("-fx-background-color: lightgreen;");
            
            updateGridHealth();
            // Clear the fault trigger node for future use
            faultTriggerNode = null;
        }
    }
    
    protected void rectify_unstable_fault() {
            
            // Perform the rectification action for the unstable fault
    		Rectification(root); // Call the method to perform the rectification
            
            // Update the grid health status
            updateGridHealth();
       
    }



    private void playSound1(String filePath1) {
        try (AudioInputStream audioInputStream = AudioSystem.getAudioInputStream(new File(filePath1))) {
            Clip clip = AudioSystem.getClip();
            clip.open(audioInputStream);
            clip.start();
            // Wait for the sound to finish playing
            clip.drain();
        } catch (UnsupportedAudioFileException | IOException | LineUnavailableException e) {
            e.printStackTrace();
        }
    }
    
    private void playSound2(String filePath2) {
        try (AudioInputStream audioInputStream = AudioSystem.getAudioInputStream(new File(filePath2))) {
            Clip clip = AudioSystem.getClip();
            clip.open(audioInputStream);
            clip.start();
            // Wait for the sound to finish playing
            clip.drain();
        } catch (UnsupportedAudioFileException | IOException | LineUnavailableException e) {
            e.printStackTrace();
        }
    }



    private void applyRoundedBorder1(VBox nodeContainer) {
        nodeContainer.setStyle(
            "-fx-background-color: lightgreen;" +
            "-fx-border-color: black;" +
            "-fx-border-width: 2;" +
            "-fx-border-radius: 15;" +
            "-fx-background-radius: 15;"
        );
        
    }
public static void main(String[] args) {
        launch(args);
    }

public class NodeSelection {
    private VBox node;
    private String option;

    public NodeSelection(VBox node, String option) {
        this.node = node;
        this.option = option;
    }

    public VBox getNode() {
        return node;
    }

    public String getOption() {
        return option;
    }
}

public class NodeData {
    private String nodeId;
    private Point2D dragAnchor;

    public NodeData(String nodeId) {
        this.nodeId = nodeId;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public Point2D getDragAnchor() {
        return dragAnchor;
    }

    public void setDragAnchor(Point2D dragAnchor) {
        this.dragAnchor = dragAnchor;
    }
}


}
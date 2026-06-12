package com.kalis.client;

import javafx.application.Application;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.logging.Level;
import java.util.logging.Logger;

import java.io.*;
import java.net.Socket;

public class StreamingClient extends Application {
    private static final Logger logger = Logger.getLogger(StreamingClient.class.getName());

    private static final String SERVER_IP = "127.0.0.1";
    private static final int SERVER_PORT = 8000;
    private static final String FFPLAY_PATH = "C:\\ffmpeg\\bin\\ffplay.exe";
    private static final int LISTEN_PORT = 9000;

    private ListView<String> videoListView;
    private ComboBox<String> protocolComboBox;
    private Button streamButton;
    private ObservableList<String> videoFilesList;

    private Process ffplayProcess = null;

    @Override
    public void start(Stage primaryStage) {
        primaryStage.setTitle("Multimedia Streaming");

        videoFilesList = FXCollections.observableArrayList(); // Για την λίστα των βίντεο
        videoListView = new ListView<>(videoFilesList);

        protocolComboBox = new ComboBox<>();
        protocolComboBox.getItems().addAll("Default", "TCP", "UDP", "RTP/UDP");
        protocolComboBox.setValue("Default");

        streamButton = new Button("Start Streaming");
        streamButton.setDisable(true);

        videoListView.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue != null) {
                streamButton.setDisable(false);
            }
        });

        streamButton.setOnAction(e -> {
            String selectedVideo = videoListView.getSelectionModel().getSelectedItem();
            String selectedProtocol = protocolComboBox.getValue();

            if (selectedVideo != null) {
                if (selectedProtocol.startsWith("Default")) {
                    selectedProtocol = autoSelectProtocol(selectedVideo);
                }
                logger.info("Selected Protocol: " + selectedProtocol);
                streamingRequest(selectedVideo, selectedProtocol);
            }
        });

        getServerContent();

        VBox layout = new VBox(10);
        layout.setPadding(new Insets(15));
        layout.getChildren().addAll(
                new Label("1. Choose Media:"),
                videoListView,
                new Label("2. Choose Transmission Protocol:"),
                protocolComboBox,
                streamButton
        );

        Scene scene = new Scene(layout, 400, 450);
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(windowEvent -> {
            logger.info("Closing client window");

            if (ffplayProcess != null && ffplayProcess.isAlive()) {
                ffplayProcess.destroy();
                logger.info("Terminating ffplay process");
            }
            System.exit(0);
        });
        primaryStage.show();
    }

    private String autoSelectProtocol(String videoName) {
        String lowerName = videoName.toLowerCase();
        if (lowerName.contains("-240p")) {
            return "TCP";
        } else if (lowerName.contains("-360p") || lowerName.contains("-480p")) {
            return "UDP";
        } else if (lowerName.contains("-720p") || lowerName.contains("-1080p")) {
            return "RTP/UDP";
        }
        return "UDP";
    }

    private void getServerContent() {
        try (Socket socket = new Socket(SERVER_IP, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

            out.println("GET_LIST");

            String response = in.readLine();
            if (response != null && !response.isEmpty()) {
                String[] files = response.split(",");
                videoFilesList.addAll(files);
            } else {
                videoFilesList.add("No files found");
            }
        } catch (IOException e) {
            logger.log(Level.SEVERE, "An error occurred when connecting with the server", e.getMessage());
            videoFilesList.add("Σφάλμα σύνδεσης με τον Server.");
        }
    }

    private void streamingRequest(String videoName, String protocol) {

        streamButton.setDisable(true);
        videoListView.setDisable(true);

        final Process ffplayProcess;

        try {
            logger.info("Starting ffplay process...");
            ProcessBuilder pb;

            if (protocol.equalsIgnoreCase("TCP")) {
                pb = new ProcessBuilder(FFPLAY_PATH,
                        "-infbuf",
                        "tcp://127.0.0.1:" + LISTEN_PORT + "?listen"
                );

            } else if (protocol.equalsIgnoreCase("RTP/UDP") || protocol.equalsIgnoreCase("RTP")) {
                pb = new ProcessBuilder(
                        FFPLAY_PATH,
                        "-infbuf",
                        "-protocol_whitelist",
                        "rtp,udp,file",
                        "rtp://127.0.0.1:" + LISTEN_PORT
                );
            } else {
                pb = new ProcessBuilder(
                        FFPLAY_PATH,
                        "-infbuf",
                        "udp://127.0.0.1:" + LISTEN_PORT);
            }

            //pb.inheritIO(); //Κάνει redirect το log output του ffplay στο sto terminal του IDE

            ffplayProcess = pb.start();
            logger.info("FFPLAY Service started at port " + LISTEN_PORT);

        } catch (IOException e) {
            logger.log(Level.SEVERE, "Αποτυχία εκκίνησης player ", e.getMessage());

            streamButton.setDisable(false);
            videoListView.setDisable(false);
            return;
        }

        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        try (Socket socket = new Socket(SERVER_IP, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {

            out.println(videoName + "," + protocol);
            logger.info("Sent Request to streaming server");
            out.flush();

        } catch (IOException e) {
            logger.log(Level.SEVERE, "Error sending request to the server");
            ffplayProcess.destroy();
            streamButton.setDisable(false);
            videoListView.setDisable(false);
            return;
        }

        new Thread(() -> {
            try {
                ffplayProcess.waitFor();
                logger.info("Player Window closed");

                // Επειδή αλλάζουμε στοιχεία του GUI από άλλο thread, χρησιμοποιούμε το Platform.runLater
                javafx.application.Platform.runLater(() -> {
                    videoListView.setDisable(false);
                    streamButton.setDisable(false);
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
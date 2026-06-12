package com.kalis.server;

import java.io.*;
import java.net.*;
import java.util.*;

import java.util.logging.Level;
import java.util.logging.Logger;

public class StreamingServer {
    private static final Logger logger = Logger.getLogger(StreamingServer.class.getName());

    private static final int PORT = 8000;
    private static final int CLIENT_PORT = 9000;
    private static final String FFMPEG_PATH = "C:\\ffmpeg\\bin\\ffmpeg.exe";
    private static final String VIDEO_DIR = "videos";

    public static void main(String[] args) {
        logger.info("Server started ");

        ConvertVideoFormats();
        ConvertVideoResolutions();

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            logger.info("Server listens at port " + PORT);

            while (true) {
                Socket clientSocket = serverSocket.accept();
                logger.info("New client connected!");
                new Thread(() -> handleClient(clientSocket)).start();
            }
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Unable to start server",e);
        }
    }

    private static void handleClient(Socket clientSocket) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
             PrintWriter out = new PrintWriter(clientSocket.getOutputStream(), true)) {

            String clientInput = in.readLine();
            if (clientInput != null) {
                if (clientInput.equals("GET_LIST")) {
                    List<String> availableFiles = getContent();
                    out.println(String.join(",", availableFiles));
                } else {
                    String[] parts = clientInput.split(",");
                    String selectedVideo = parts[0];
                    String protocol = (parts.length > 1) ? parts[1] : "UDP";
                    logger.info("Streaming " + selectedVideo + " via " + protocol);
                    streamVideo(selectedVideo, "127.0.0.1", CLIENT_PORT, protocol);
                }
            }
        } catch (IOException e) {
            logger.log(Level.WARNING, "There was a connection problem", e);
        }
    }

    private static void ConvertVideoFormats() {
        String[] formats = { ".mp4", ".mkv", ".avi" };

        File dir = new File(VIDEO_DIR);
        if (!dir.exists()){
            logger.warning("The content directory does not exist");
            return;
        }

        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            logger.warning("The content directory is empty");
            return;
        }

        for (File file : files) {
            String filename = file.getName();
            String extension;

            int i = filename.lastIndexOf('.');
            if (i > 0) {
                extension = filename.substring(i);
                if (List.of(formats).contains(extension)) {
                    for (String format : formats) {
                        String baseName = filename.substring(0, filename.lastIndexOf("."));
                        File targetFile = new File(VIDEO_DIR + File.separator + baseName + format);

                        if (!targetFile.exists()) {
                            logger.info("Converting " + filename + " to " + targetFile.getName() + "...");
                            try {
                                ProcessBuilder pb = new ProcessBuilder(
                                        FFMPEG_PATH, "-i", file.getAbsolutePath(),
                                        "-c:v", "libx264", "-crf", "23",
                                        targetFile.getAbsolutePath()
                                );

                                // Βοήθουν
                                pb.inheritIO();
                                pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
                                pb.redirectError(ProcessBuilder.Redirect.DISCARD);

                                Process process = pb.start();
                                int exitCode = process.waitFor();

                                if (exitCode == 0) {
                                    logger.info("Successful conversion");
                                } else {
                                    logger.warning("Conversion failed with exit code:" + exitCode);
                                }
                            } catch (Exception e) {
                                logger.log(Level.SEVERE, "Converting process could not be completed!", e);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void ConvertVideoResolutions() {
        String[] resolutions = {"1920x1080", "1280x720", "854x480",  "640x360", "426x240"};
        String[] resAltNames = {"1080", "720", "480", "360", "240"};

        File dir = new File(VIDEO_DIR);
        if (!dir.exists()){
            logger.warning("The content directory does not exist");
            return;
        }

        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            logger.warning("The content directory is empty");
            return;
        }

        for (File file : files) {
            String filename = file.getName();
            if (!filename.contains("-") || !filename.contains(".")) continue;

            String extension = filename.substring(filename.lastIndexOf('.'));

            try {
                String res = filename.substring(filename.lastIndexOf('-') + 1, filename.lastIndexOf('.') - 1);

                if (List.of(resAltNames).contains(res)){
                    for (int i = 0; i < resolutions.length; i++) {
                        String baseName = filename.substring(0, filename.lastIndexOf("-"));
                        File targetFile = new File(VIDEO_DIR + File.separator + baseName + "-" + resAltNames[i] + "p" + extension);

                        if (Integer.parseInt(res) > Integer.parseInt(resAltNames[i]) && !targetFile.exists()) {
                            logger.info("Converting " + filename + " to " + targetFile.getName() + "...");

                            ProcessBuilder pb = new ProcessBuilder(
                                    FFMPEG_PATH, "-i", file.getAbsolutePath(),
                                    "-c:v", "libx264", "-crf", "23", "-s", resolutions[i],
                                    targetFile.getAbsolutePath()
                            );

                            // Βοήθουν
                            pb.inheritIO();
                            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
                            pb.redirectError(ProcessBuilder.Redirect.DISCARD);

                            Process process = pb.start();
                            int exitCode = process.waitFor();

                            if (exitCode == 0) {
                                logger.info("Successful conversion");
                            } else {
                                logger.warning("Conversion failed with exit code:" + exitCode);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                logger.log(Level.SEVERE, "Converting process could not be completed!", e);
            }
        }
    }

    private static List<String> getContent() {
        File dir = new File(VIDEO_DIR);
        List<String> fileList = new ArrayList<>();
        if (dir.exists() && dir.listFiles() != null) {
            for (File f : dir.listFiles()) {
                if (f.isFile()) {
                    fileList.add(f.getName());
                }
            }
        }
        return fileList;
    }

    private static void streamVideo(String fileName, String clientIp, int port, String protocol) {
        File videoFile = new File(VIDEO_DIR + File.separator + fileName);
        try {
            String ffmpegProtocol = protocol.toLowerCase().trim();
            String format = "mpegts"; // Default για TCP και UDP

            if (ffmpegProtocol.contains("rtp")) {
                ffmpegProtocol = "rtp";
                format = "rtp_mpegts"; // ΑΛΛΑΓΗ: rtp_mpegts αντί για σκέτο rtp!
            }

            String outputUrl = ffmpegProtocol + "://" + clientIp + ":" + port;

            ProcessBuilder pb = new ProcessBuilder(
                    FFMPEG_PATH, "-re", "-i", videoFile.getAbsolutePath(),
                    "-f", format, outputUrl
            );

            pb.inheritIO();
            pb.start();
            logger.info("Streaming started " + "["+ outputUrl + "]");

        } catch (IOException e) {
            logger.log(Level.SEVERE,"FFMPEG failed to stream", e);
        }
    }
}
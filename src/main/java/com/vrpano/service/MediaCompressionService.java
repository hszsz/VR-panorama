package com.vrpano.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

@Slf4j
@Service
public class MediaCompressionService {

    @Value("${compression.image.quality:0.85}")
    private float imageQuality;

    @Value("${compression.image.max-compression-attempts:3}")
    private int maxCompressionAttempts;

    @Value("${compression.video.crf:20}")
    private int videoCrf;

    @Value("${compression.video.preset:slow}")
    private String videoPreset;

    @Value("${compression.video.audio-bitrate:128k}")
    private String audioBitrate;

    @Value("${compression.ffmpeg.path:ffmpeg}")
    private String ffmpegPath;

    @Value("${compression.min-savings-percent:40}")
    private double minSavingsPercent;

    private static final List<String> IMAGE_EXTENSIONS = Arrays.asList(".jpg", ".jpeg", ".png", ".webp");
    private static final List<String> VIDEO_EXTENSIONS = Arrays.asList(".mp4", ".mov", ".mkv", ".flv", ".webm", ".avi");

    public CompressionResult compressImage(Path inputPath) {
        CompressionResult result = new CompressionResult();
        result.setInputPath(inputPath.toString());
        result.setOriginalSize(getFileSize(inputPath));
        result.setMediaType("image");

        if (!Files.exists(inputPath)) {
            result.setSuccess(false);
            result.setMessage("输入文件不存在");
            return result;
        }

        String fileName = inputPath.getFileName().toString().toLowerCase();
        String extension = fileName.substring(fileName.lastIndexOf("."));

        if (!IMAGE_EXTENSIONS.contains(extension)) {
            result.setSuccess(false);
            result.setMessage("不支持的图片格式: " + extension);
            log.warn("不支持的图片格式: {}", extension);
            return result;
        }

        File inputFile = inputPath.toFile();
        File tempFile = new File(inputFile.getParent(), "compressed_" + inputFile.getName());

        try {
            BufferedImage originalImage = ImageIO.read(inputFile);
            if (originalImage == null) {
                result.setSuccess(false);
                result.setMessage("无法读取图片");
                log.warn("无法读取图片: {}", inputPath);
                return result;
            }

            int width = originalImage.getWidth();
            int height = originalImage.getHeight();
            result.setOriginalDimensions(width + "x" + height);

            float currentQuality = imageQuality;
            boolean compressionSuccess = false;

            for (int attempt = 1; attempt <= maxCompressionAttempts; attempt++) {
                if (tempFile.exists()) {
                    tempFile.delete();
                }

                String outputFormat = getImageFormat(extension);
                saveImageWithQuality(originalImage, tempFile, outputFormat, currentQuality);

                long compressedSize = tempFile.exists() ? tempFile.length() : result.getOriginalSize();
                double savingsPercent = (1.0 - (double) compressedSize / result.getOriginalSize()) * 100;

                log.info("图片压缩尝试 {}/{} - 质量: {}, 原始: {} bytes, 压缩后: {} bytes, 节省: {:.2f}%",
                        attempt, maxCompressionAttempts, currentQuality,
                        result.getOriginalSize(), compressedSize, savingsPercent);

                if (savingsPercent >= minSavingsPercent) {
                    compressionSuccess = true;
                    result.setCompressedSize(compressedSize);
                    result.setSavingsPercent(savingsPercent);
                    result.setFinalQuality(currentQuality);
                    break;
                }

                currentQuality = Math.max(0.5f, currentQuality - 0.1f);
            }

            if (compressionSuccess) {
                Files.copy(tempFile.toPath(), inputPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                result.setSuccess(true);
                result.setMessage(String.format("图片压缩成功，节省 %.2f%%", result.getSavingsPercent()));
                result.setOutputPath(inputPath.toString());
                log.info("图片压缩完成 - 原始: {} bytes, 压缩后: {} bytes, 节省: {:.2f}%, 尺寸: {}x{}",
                        result.getOriginalSize(), result.getCompressedSize(),
                        result.getSavingsPercent(), width, height);
            } else {
                result.setSuccess(false);
                result.setMessage("无法在保持质量的前提下达到目标压缩率");
                log.info("图片压缩未达到目标压缩率，保留原始文件");
            }

            Files.deleteIfExists(tempFile.toPath());

        } catch (IOException e) {
            result.setSuccess(false);
            result.setMessage("图片压缩失败: " + e.getMessage());
            log.error("图片压缩失败: {}", inputPath, e);
            try {
                Files.deleteIfExists(tempFile.toPath());
            } catch (IOException ignored) {
            }
        }

        return result;
    }

    public CompressionResult compressVideo(Path inputPath) {
        CompressionResult result = new CompressionResult();
        result.setInputPath(inputPath.toString());
        result.setOriginalSize(getFileSize(inputPath));
        result.setMediaType("video");

        if (!Files.exists(inputPath)) {
            result.setSuccess(false);
            result.setMessage("输入文件不存在");
            return result;
        }

        String fileName = inputPath.getFileName().toString().toLowerCase();
        String extension = fileName.substring(fileName.lastIndexOf("."));

        if (!VIDEO_EXTENSIONS.contains(extension)) {
            result.setSuccess(false);
            result.setMessage("不支持的视频格式: " + extension);
            log.warn("不支持的视频格式: {}", extension);
            return result;
        }

        File inputFile = inputPath.toFile();
        File tempFile = new File(inputFile.getParent(), "compressed_" + inputFile.getName().replace(extension, ".mp4"));

        try {
            int currentCrf = videoCrf;
            boolean compressionSuccess = false;

            for (int attempt = 1; attempt <= maxCompressionAttempts; attempt++) {
                if (tempFile.exists()) {
                    tempFile.delete();
                }

                boolean processSuccess = executeFfmpegCompression(inputFile, tempFile, currentCrf);

                if (!processSuccess || !tempFile.exists()) {
                    log.warn("视频压缩尝试 {} 失败", attempt);
                    currentCrf += 2;
                    continue;
                }

                long compressedSize = tempFile.length();
                double savingsPercent = (1.0 - (double) compressedSize / result.getOriginalSize()) * 100;

                log.info("视频压缩尝试 {}/{} - CRF: {}, 原始: {} bytes, 压缩后: {} bytes, 节省: {:.2f}%",
                        attempt, maxCompressionAttempts, currentCrf,
                        result.getOriginalSize(), compressedSize, savingsPercent);

                if (savingsPercent >= minSavingsPercent) {
                    compressionSuccess = true;
                    result.setCompressedSize(compressedSize);
                    result.setSavingsPercent(savingsPercent);
                    result.setFinalQuality(currentCrf);
                    break;
                }

                currentCrf += 2;
            }

            if (compressionSuccess) {
                Files.copy(tempFile.toPath(), inputPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                result.setSuccess(true);
                result.setMessage(String.format("视频压缩成功，节省 %.2f%%", result.getSavingsPercent()));
                result.setOutputPath(inputPath.toString());
                log.info("视频压缩完成 - 原始: {} bytes, 压缩后: {} bytes, 节省: {:.2f}%, CRF: {}",
                        result.getOriginalSize(), result.getCompressedSize(),
                        result.getSavingsPercent(), result.getFinalQuality());
            } else {
                result.setSuccess(false);
                result.setMessage("无法在保持质量的前提下达到目标压缩率");
                log.info("视频压缩未达到目标压缩率，保留原始文件");
            }

            Files.deleteIfExists(tempFile.toPath());

        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage("视频压缩失败: " + e.getMessage());
            log.error("视频压缩失败: {}", inputPath, e);
            try {
                Files.deleteIfExists(tempFile.toPath());
            } catch (IOException ignored) {
            }
        }

        return result;
    }

    private boolean executeFfmpegCompression(File inputFile, File outputFile, int crf) throws IOException, InterruptedException {
        List<String> command = Arrays.asList(
                ffmpegPath,
                "-i", inputFile.getAbsolutePath(),
                "-c:v", "libx265",
                "-crf", String.valueOf(crf),
                "-preset", videoPreset,
                "-c:a", "aac",
                "-b:a", audioBitrate,
                "-movflags", "+faststart",
                "-vf", "scale=-2:-2",
                "-y",
                outputFile.getAbsolutePath()
        );

        log.debug("执行ffmpeg命令: {}", String.join(" ", command));

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);

        Process process = processBuilder.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
            }
        }

        int exitCode = process.waitFor();

        if (exitCode != 0) {
            log.error("ffmpeg执行失败，退出码: {}, 输出: {}", exitCode, output);
            return false;
        }

        return true;
    }

    private void saveImageWithQuality(BufferedImage image, File outputFile, String format, float quality) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(format);
        if (!writers.hasNext()) {
            throw new IOException("找不到 " + format + " 格式的ImageWriter");
        }

        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(outputFile)) {
            writer.setOutput(ios);

            ImageWriteParam writeParam = writer.getDefaultWriteParam();
            if (writeParam.canWriteCompressed()) {
                writeParam.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                writeParam.setCompressionQuality(quality);
            }

            writer.write(null, new IIOImage(image, null, null), writeParam);
        } finally {
            writer.dispose();
        }
    }

    private String getImageFormat(String extension) {
        if (extension.equalsIgnoreCase(".png")) {
            return "png";
        } else if (extension.equalsIgnoreCase(".webp")) {
            return "webp";
        }
        return "jpg";
    }

    /**
     * 将音频文件转换为 MP3 格式。
     * 主要用于 FLAC 等无损格式转码为浏览器兼容的 MP3。
     *
     * @param inputPath  输入音频文件路径
     * @param outputPath 输出 MP3 文件路径
     * @return 转换结果
     */
    public CompressionResult convertToMp3(Path inputPath, Path outputPath) {
        CompressionResult result = new CompressionResult();
        result.setInputPath(inputPath.toString());
        result.setOriginalSize(getFileSize(inputPath));
        result.setMediaType("audio");

        if (!Files.exists(inputPath)) {
            result.setSuccess(false);
            result.setMessage("输入文件不存在: " + inputPath);
            log.warn("音频转换失败 - 输入文件不存在: {}", inputPath);
            return result;
        }

        try {
            List<String> command = Arrays.asList(
                    ffmpegPath,
                    "-i", inputPath.toAbsolutePath().toString(),
                    "-c:a", "libmp3lame",
                    "-b:a", "192k",
                    "-ar", "44100",
                    "-ac", "2",
                    "-y",
                    outputPath.toAbsolutePath().toString()
            );

            log.info("执行音频转换: {}", String.join(" ", command));

            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);

            Process process = processBuilder.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            int exitCode = process.waitFor();

            if (exitCode != 0) {
                log.error("音频转换失败 - 退出码: {}, 输出: {}", exitCode, output);
                result.setSuccess(false);
                result.setMessage("音频转换失败: ffmpeg退出码为" + exitCode);
                return result;
            }

            long outputSize = getFileSize(outputPath);
            result.setSuccess(true);
            result.setCompressedSize(outputSize);
            result.setOutputPath(outputPath.toString());
            result.setMessage(String.format("音频转换成功: %d -> %d bytes", result.getOriginalSize(), outputSize));

            log.info("音频转换完成: {} -> {}, 大小: {} -> {} bytes",
                    inputPath.getFileName(), outputPath.getFileName(),
                    result.getOriginalSize(), outputSize);

        } catch (IOException | InterruptedException e) {
            log.error("音频转换异常: {}", e.getMessage(), e);
            result.setSuccess(false);
            result.setMessage("音频转换异常: " + e.getMessage());
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }

        return result;
    }

    private long getFileSize(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0;
        }
    }

    public boolean isImageFile(String filename) {
        if (filename == null) return false;
        String extension = filename.substring(filename.lastIndexOf(".")).toLowerCase();
        return IMAGE_EXTENSIONS.contains(extension);
    }

    public boolean isVideoFile(String filename) {
        if (filename == null) return false;
        String extension = filename.substring(filename.lastIndexOf(".")).toLowerCase();
        return VIDEO_EXTENSIONS.contains(extension);
    }

    public static class CompressionResult {
        private String inputPath;
        private String outputPath;
        private long originalSize;
        private long compressedSize;
        private double savingsPercent;
        private String mediaType;
        private boolean success;
        private String message;
        private Object finalQuality;
        private String originalDimensions;

        public String getInputPath() { return inputPath; }
        public void setInputPath(String inputPath) { this.inputPath = inputPath; }
        public String getOutputPath() { return outputPath; }
        public void setOutputPath(String outputPath) { this.outputPath = outputPath; }
        public long getOriginalSize() { return originalSize; }
        public void setOriginalSize(long originalSize) { this.originalSize = originalSize; }
        public long getCompressedSize() { return compressedSize; }
        public void setCompressedSize(long compressedSize) { this.compressedSize = compressedSize; }
        public double getSavingsPercent() { return savingsPercent; }
        public void setSavingsPercent(double savingsPercent) { this.savingsPercent = savingsPercent; }
        public String getMediaType() { return mediaType; }
        public void setMediaType(String mediaType) { this.mediaType = mediaType; }
        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        public Object getFinalQuality() { return finalQuality; }
        public void setFinalQuality(Object finalQuality) { this.finalQuality = finalQuality; }
        public String getOriginalDimensions() { return originalDimensions; }
        public void setOriginalDimensions(String originalDimensions) { this.originalDimensions = originalDimensions; }
    }
}

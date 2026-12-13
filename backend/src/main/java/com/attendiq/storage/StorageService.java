package com.attendiq.storage;

import com.attendiq.common.BusinessException;
import com.attendiq.common.CryptoUtil;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.institution.Institution;
import com.attendiq.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
public class StorageService {

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "pdf");
    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final AttendIQProperties.Storage storageConfig;
    private final Path rootDir;
    private final AttachmentRepository attachmentRepository;
    private final HttpClient httpClient;

    public StorageService(AttendIQProperties properties, AttachmentRepository attachmentRepository) {
        this.storageConfig = properties.getStorage();
        this.rootDir = Paths.get(this.storageConfig.getPath()).toAbsolutePath().normalize();
        this.attachmentRepository = attachmentRepository;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        if (isS3Mode()) {
            if (isBlank(storageConfig.getEndpoint()) || isBlank(storageConfig.getBucket())
                    || isBlank(storageConfig.getAccessKey()) || isBlank(storageConfig.getSecretKey())) {
                throw new IllegalStateException("STORAGE_TYPE=s3 requires STORAGE_ENDPOINT, STORAGE_BUCKET, STORAGE_ACCESS_KEY, and STORAGE_SECRET_KEY.");
            }
        } else if (!isDisabledMode()) {
            try {
                Files.createDirectories(this.rootDir);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot initialize private storage directory", e);
            }
        }
    }

    public record StoredFileResult(Attachment attachment, boolean duplicateHashExists, byte[] bytes) {}

    public StoredFileResult storeExcuseDocument(MultipartFile file, Institution institution, User owner, int retentionDays) {
        if (isDisabledMode()) {
            throw new BusinessException("Document uploads are disabled until persistent cloud object storage is configured.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Document file is required.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new BusinessException("Document exceeds maximum 10MB limit.");
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        String ext = extractExtension(originalName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException("Only JPG, PNG, and PDF files are permitted.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException("Failed to read uploaded file.");
        }

        String detectedMime = validateMagicBytes(bytes, ext);
        String sha256 = CryptoUtil.sha256Hex(bytes);
        boolean duplicate = attachmentRepository.existsByInstitutionIdAndSha256Hash(institution.getId(), sha256);

        String storageKey = institution.getId() + "/excuses/" + UUID.randomUUID() + "." + ext;
        if (isS3Mode()) {
            putS3Object(storageKey, bytes, detectedMime, sha256);
        } else {
            Path targetPath = rootDir.resolve(storageKey).normalize();
            if (!targetPath.startsWith(rootDir)) {
                throw new BusinessException("Invalid storage path.");
            }
            try {
                Files.createDirectories(targetPath.getParent());
                Files.write(targetPath, bytes);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to write attachment to private storage", e);
            }
        }

        Attachment att = new Attachment();
        att.setInstitution(institution);
        att.setOwnerUser(owner);
        att.setOriginalFilename(originalName);
        att.setStorageKey(storageKey);
        att.setContentType(detectedMime);
        att.setFileSize(bytes.length);
        att.setSha256Hash(sha256);
        att.setPurpose("EXCUSE_DOCUMENT");
        att.setRetentionUntil(Instant.now().plus(retentionDays, ChronoUnit.DAYS));
        att = attachmentRepository.save(att);

        return new StoredFileResult(att, duplicate, bytes);
    }

    public byte[] loadBytes(Attachment attachment) {
        if (isDisabledMode()) {
            throw new ResourceNotFoundException("Stored attachment file unavailable without persistent storage.");
        }
        if (isS3Mode()) {
            return getS3Object(attachment.getStorageKey());
        }
        Path targetPath = rootDir.resolve(attachment.getStorageKey()).normalize();
        if (!targetPath.startsWith(rootDir) || !Files.exists(targetPath)) {
            throw new ResourceNotFoundException("Stored attachment file not found.");
        }
        try {
            return Files.readAllBytes(targetPath);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read stored attachment", e);
        }
    }

    @Transactional
    public void deleteAttachment(Attachment attachment) {
        if (isS3Mode()) {
            deleteS3Object(attachment.getStorageKey());
        } else if (!isDisabledMode()) {
            Path targetPath = rootDir.resolve(attachment.getStorageKey()).normalize();
            if (targetPath.startsWith(rootDir)) {
                try {
                    Files.deleteIfExists(targetPath);
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to remove stored attachment file", e);
                }
            }
        }
        attachmentRepository.delete(attachment);
    }

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public int purgeExpiredAttachments() {
        List<Attachment> expired = attachmentRepository.findByRetentionUntilBefore(Instant.now());
        int purged = 0;
        for (Attachment attachment : expired) {
            try {
                deleteAttachment(attachment);
                purged++;
            } catch (RuntimeException ignored) {
                // Retry next retention cycle if storage backend is temporarily unreachable
            }
        }
        return purged;
    }

    private boolean isS3Mode() {
        return "s3".equalsIgnoreCase(storageConfig.getType());
    }

    private boolean isDisabledMode() {
        return "disabled".equalsIgnoreCase(storageConfig.getType());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void putS3Object(String key, byte[] bytes, String contentType, String payloadSha256) {
        try {
            URI uri = s3ObjectUri(key);
            HttpRequest.Builder req = signS3Request("PUT", uri, payloadSha256, contentType);
            HttpResponse<byte[]> res = httpClient.send(req.PUT(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IllegalStateException("S3 object upload failed with status " + res.statusCode());
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("Failed to upload attachment to S3 storage", e);
        }
    }

    private byte[] getS3Object(String key) {
        try {
            URI uri = s3ObjectUri(key);
            String emptyHash = CryptoUtil.sha256Hex(new byte[0]);
            HttpRequest.Builder req = signS3Request("GET", uri, emptyHash, null);
            HttpResponse<byte[]> res = httpClient.send(req.GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() == 404) {
                throw new ResourceNotFoundException("Stored attachment file not found.");
            }
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IllegalStateException("S3 object download failed with status " + res.statusCode());
            }
            return res.body();
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("Failed to download attachment from S3 storage", e);
        }
    }

    private void deleteS3Object(String key) {
        try {
            URI uri = s3ObjectUri(key);
            String emptyHash = CryptoUtil.sha256Hex(new byte[0]);
            HttpRequest.Builder req = signS3Request("DELETE", uri, emptyHash, null);
            HttpResponse<byte[]> res = httpClient.send(req.DELETE().build(), HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 404 && (res.statusCode() < 200 || res.statusCode() >= 300)) {
                throw new IllegalStateException("S3 object deletion failed with status " + res.statusCode());
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("Failed to delete attachment from S3 storage", e);
        }
    }

    private URI s3ObjectUri(String key) {
        String base = storageConfig.getEndpoint().replaceFirst("/+$", "");
        String cleanKey = key.replaceFirst("^/+", "");
        return URI.create(base + "/" + storageConfig.getBucket() + "/" + cleanKey);
    }

    private HttpRequest.Builder signS3Request(String method, URI uri, String payloadHash, String contentType) {
        Instant now = Instant.now();
        String amzDate = AMZ_DATE.format(now);
        String shortDate = SHORT_DATE.format(now);
        String region = isBlank(storageConfig.getRegion()) ? "auto" : storageConfig.getRegion();
        String host = uri.getPort() > 0 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
        String canonicalHeaders = "host:" + host + "\nx-amz-content-sha256:" + payloadHash + "\nx-amz-date:" + amzDate + "\n";
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";
        String canonicalRequest = method + "\n" + uri.getRawPath() + "\n\n" + canonicalHeaders + "\n" + signedHeaders + "\n" + payloadHash;
        String scope = shortDate + "/" + region + "/s3/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n" + CryptoUtil.sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));
        byte[] signingKey = deriveSigV4Key(storageConfig.getSecretKey(), shortDate, region, "s3");
        String signature = HexFormat.of().formatHex(hmacSha256(signingKey, stringToSign));
        String authHeader = String.format(Locale.ROOT,
                "AWS4-HMAC-SHA256 Credential=%s/%s, SignedHeaders=%s, Signature=%s",
                storageConfig.getAccessKey(), scope, signedHeaders, signature);

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("x-amz-content-sha256", payloadHash)
                .header("x-amz-date", amzDate)
                .header("Authorization", authHeader);
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return builder;
    }

    private static byte[] deriveSigV4Key(String secret, String dateStamp, String region, String service) {
        byte[] kDate = hmacSha256(("AWS4" + secret).getBytes(StandardCharsets.UTF_8), dateStamp);
        byte[] kRegion = hmacSha256(kDate, region);
        byte[] kService = hmacSha256(kRegion, service);
        return hmacSha256(kService, "aws4_request");
    }

    private static byte[] hmacSha256(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    private static String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) return "document.bin";
        String base = Paths.get(name).getFileName().toString();
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String extractExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        if (idx < 0 || idx == filename.length() - 1) return "";
        return filename.substring(idx + 1).toLowerCase();
    }

    private static String validateMagicBytes(byte[] bytes, String ext) {
        if (bytes.length < 4) {
            throw new BusinessException("Uploaded file is corrupted or too small.");
        }
        // JPEG: FF D8 FF
        if ((ext.equals("jpg") || ext.equals("jpeg"))
                && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG: 89 50 4E 47
        if (ext.equals("png")
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        // PDF: %PDF
        if (ext.equals("pdf")
                && bytes[0] == 0x25 && bytes[1] == 0x50 && bytes[2] == 0x44 && bytes[3] == 0x46) {
            return "application/pdf";
        }
        throw new BusinessException("File signature does not match declared file extension ." + ext);
    }
}

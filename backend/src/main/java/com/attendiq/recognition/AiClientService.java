package com.attendiq.recognition;

import com.attendiq.common.BusinessException;
import com.attendiq.config.AttendIQProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

@Service
public class AiClientService {

    private static final Logger log = LoggerFactory.getLogger(AiClientService.class);

    private final RestClient aiRestClient;
    private final ObjectMapper objectMapper;
    private final AttendIQProperties properties;

    public AiClientService(RestClient aiRestClient, ObjectMapper objectMapper, AttendIQProperties properties) {
        this.aiRestClient = aiRestClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public JsonNode getStatus() {
        if (properties.isDemoMode()) {
            return objectMapper.createObjectNode()
                    .put("status", "disabled in demo")
                    .put("ai_available", false)
                    .put("message", "Facial recognition is disabled in the public sample workspace.");
        }
        try {
            return aiRestClient.get().uri("/status").retrieve().body(JsonNode.class);
        } catch (Exception e) {
            return objectMapper.createObjectNode()
                    .put("status", "offline")
                    .put("ai_available", false)
                    .put("message", "The AI service is currently unavailable.");
        }
    }

    public JsonNode enrollFaces(List<byte[]> images, List<String> filenames) {
        try {
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            for (int i = 0; i < images.size(); i++) {
                String fname = i < filenames.size() ? filenames.get(i) : ("sample_" + i + ".jpg");
                body.add("images", filePart(images.get(i), fname, MediaType.IMAGE_JPEG));
            }
            return aiRestClient.post()
                    .uri("/api/v1/faces/enroll")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            log.warn("AI service enrollFaces failed: {}", e.getMessage());
            throw new BusinessException("AI face service is currently unavailable. Please use manual or QR attendance.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public JsonNode verifyLive(List<byte[]> frames, String challengeType, List<List<Double>> referenceEmbeddings) {
        try {
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            for (int i = 0; i < frames.size(); i++) {
                body.add("frames", filePart(frames.get(i), "frame_" + i + ".jpg", MediaType.IMAGE_JPEG));
            }
            body.add("challenge_type", challengeType);
            body.add("reference_embeddings", objectMapper.writeValueAsString(referenceEmbeddings));

            return aiRestClient.post()
                    .uri("/api/v1/liveness/verify")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            log.warn("AI service verifyLive failed: {}", e.getMessage());
            throw new BusinessException("AI verification service is unavailable. Use QR or manual attendance instead.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        } catch (Exception e) {
            throw new BusinessException("Failed to prepare verification payload.");
        }
    }

    public JsonNode recognizeClass(byte[] imageBytes, String filename, Map<String, List<List<Double>>> rosterEmbeddings, double threshold) {
        try {
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("image", filePart(imageBytes, filename != null ? filename : "classroom.jpg", MediaType.IMAGE_JPEG));
            body.add("known_encodings", objectMapper.writeValueAsString(rosterEmbeddings));
            body.add("threshold", String.valueOf(threshold));

            return aiRestClient.post()
                    .uri("/api/v1/faces/recognize-class")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            log.warn("AI service recognizeClass failed: {}", e.getMessage());
            throw new BusinessException("AI classroom recognition service is unavailable.", HttpStatus.SERVICE_UNAVAILABLE);
        } catch (Exception e) {
            throw new BusinessException("Failed to prepare classroom recognition request.");
        }
    }

    public JsonNode analyzeDocument(byte[] fileBytes, String filename, String contentType) {
        try {
            MediaType mediaType = contentType != null ? MediaType.parseMediaType(contentType) : MediaType.APPLICATION_OCTET_STREAM;
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("document", filePart(fileBytes, filename != null ? filename : "document", mediaType));
            return aiRestClient.post()
                    .uri("/api/v1/documents/analyze")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception e) {
            log.warn("AI service document analysis unavailable: {}", e.getMessage());
            return null;
        }
    }

    public JsonNode predictAttendance(Map<String, Object> payload) {
        try {
            return aiRestClient.post()
                    .uri("/api/v1/predictions/attendance")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception e) {
            log.debug("AI prediction endpoint unavailable, using deterministic fallback: {}", e.getMessage());
            return null;
        }
    }

    private static HttpEntity<ByteArrayResource> filePart(byte[] bytes, String filename, MediaType mediaType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        return new HttpEntity<>(new NamedByteResource(bytes, filename), headers);
    }

    private static class NamedByteResource extends ByteArrayResource {
        private final String filename;

        NamedByteResource(byte[] byteArray, String filename) {
            super(byteArray);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }
    }
}

package com.attendiq;

import com.attendiq.config.AttendIQProperties;
import com.attendiq.config.ProductionConfigValidator;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.Institution;
import com.attendiq.storage.Attachment;
import com.attendiq.storage.AttachmentRepository;
import com.attendiq.storage.StorageService;
import com.attendiq.user.User;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockMultipartFile;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StorageAndDemoModeTest {

    @Test
    void s3CompatibleStorageSupportsSignedPutGetAndDeleteAndRetentionCleanup() throws Exception {
        Map<String, byte[]> bucket = new ConcurrentHashMap<>();
        String versionId = "b2+version/=?*~";
        HttpServer s3Server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s3Server.createContext("/attendiq-test/", exchange -> {
            String key = exchange.getRequestURI().getPath();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !auth.startsWith("AWS4-HMAC-SHA256 ")) {
                exchange.sendResponseHeaders(403, -1);
                exchange.close();
                return;
            }
            switch (exchange.getRequestMethod()) {
                case "PUT" -> {
                    byte[] body = exchange.getRequestBody().readAllBytes();
                    bucket.put(key, body);
                    exchange.sendResponseHeaders(200, -1);
                }
                case "GET" -> {
                    byte[] body = bucket.get(key);
                    if (body == null) {
                        exchange.sendResponseHeaders(404, -1);
                    } else {
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                    }
                }
                case "HEAD" -> {
                    if (bucket.containsKey(key)) {
                        exchange.getResponseHeaders().set("x-amz-version-id", versionId);
                        exchange.sendResponseHeaders(200, -1);
                    } else {
                        exchange.sendResponseHeaders(404, -1);
                    }
                }
                case "DELETE" -> {
                    if ("versionId=b2%2Bversion%2F%3D%3F%2A~".equals(exchange.getRequestURI().getRawQuery())) {
                        bucket.remove(key);
                        exchange.sendResponseHeaders(204, -1);
                    } else {
                        exchange.sendResponseHeaders(400, -1);
                    }
                }
                default -> exchange.sendResponseHeaders(405, -1);
            }
            exchange.close();
        });
        s3Server.start();

        try {
            AttendIQProperties props = new AttendIQProperties();
            props.getStorage().setType("s3");
            props.getStorage().setEndpoint("http://127.0.0.1:" + s3Server.getAddress().getPort());
            props.getStorage().setBucket("attendiq-test");
            props.getStorage().setRegion("us-east-1");
            props.getStorage().setAccessKey("test-access");
            props.getStorage().setSecretKey("test-secret");

            AttachmentRepository repo = mock(AttachmentRepository.class);
            when(repo.existsByInstitutionIdAndSha256Hash(any(), any())).thenReturn(false);
            when(repo.save(any(Attachment.class))).thenAnswer(inv -> inv.getArgument(0));

            StorageService service = new StorageService(props, repo);
            Institution inst = new Institution();
            User owner = new User();
            byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
            MockMultipartFile file = new MockMultipartFile("document", "note.png", "image/png", png);

            props.getStorage().setUploadsEnabled(false);
            assertThrows(BusinessException.class, () -> service.storeExcuseDocument(file, inst, owner, 30));
            assertTrue(bucket.isEmpty());
            props.getStorage().setUploadsEnabled(true);
            var stored = service.storeExcuseDocument(file, inst, owner, 30);
            StorageService restarted = new StorageService(props, repo);
            assertArrayEquals(png, restarted.loadBytes(stored.attachment()));
            assertEquals(1, bucket.size());

            stored.attachment().setRetentionUntil(Instant.now().minusSeconds(1));
            assertThrows(ResourceNotFoundException.class, () -> restarted.loadBytes(stored.attachment()));
            when(repo.findByRetentionUntilBefore(any(Instant.class))).thenReturn(List.of(stored.attachment()));
            int purged = restarted.purgeExpiredAttachments();
            assertEquals(1, purged);
            assertTrue(bucket.isEmpty());
        } finally {
            s3Server.stop(0);
        }
    }

    @Test
    void s3ModeFailsFastWhenCredentialsMissing() {
        AttendIQProperties props = new AttendIQProperties();
        props.getStorage().setType("s3");
        AttachmentRepository repo = mock(AttachmentRepository.class);
        assertThrows(IllegalStateException.class, () -> new StorageService(props, repo));
    }

    @Test
    void demoCannotUseConfiguredStorageOrCleanUpExternalFiles() {
        AttendIQProperties props = new AttendIQProperties();
        props.setDemoMode(true);
        props.getStorage().setType("s3");
        AttachmentRepository repo = mock(AttachmentRepository.class);
        StorageService service = new StorageService(props, repo);

        assertThrows(BusinessException.class, () -> service.storeExcuseDocument(null, null, null, 30));
        assertThrows(BusinessException.class, () -> service.deleteAttachment(new Attachment()));
        assertEquals(0, service.purgeExpiredAttachments());
        verifyNoInteractions(repo);
    }

    @Test
    void productionConfigValidatorRejectsPlaceholderSecrets() {
        MockEnvironment env = new MockEnvironment().withProperty("dummy", "1");
        env.setActiveProfiles("prod");
        AttendIQProperties props = new AttendIQProperties();
        props.getJwt().setSecret("dev-only-change-this-secret-key-at-least-64-characters-long-for-hs512-signing");
        props.getBiometric().setEncryptionKey("dev-only-32-byte-encryption-key!");
        props.getAiService().setToken("dev-ai-service-token-change-me");

        ProductionConfigValidator validator = new ProductionConfigValidator(env, props);
        assertThrows(IllegalStateException.class, () -> {
            var m = ProductionConfigValidator.class.getDeclaredMethod("validate");
            m.setAccessible(true);
            try {
                m.invoke(validator);
            } catch (java.lang.reflect.InvocationTargetException ite) {
                if (ite.getCause() instanceof RuntimeException re) throw re;
                throw ite;
            }
        });

        String originalName = "proof-" + "a".repeat(20) + ".png";
        assertTrue(originalName.getBytes(StandardCharsets.UTF_8).length > 10);
    }
}

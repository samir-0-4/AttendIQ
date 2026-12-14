package com.attendiq.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "attendiq")
public class AttendIQProperties {

    private String frontendUrl = "http://localhost:5173";
    private boolean cookieSecure = false;
    private String cookieSameSite = "Lax";
    private boolean demoMode = false;
    private Jwt jwt = new Jwt();
    private Biometric biometric = new Biometric();
    private AiService aiService = new AiService();
    private Llm llm = new Llm();
    private Storage storage = new Storage();
    private Mail mail = new Mail();

    public String getFrontendUrl() { return frontendUrl; }
    public void setFrontendUrl(String frontendUrl) { this.frontendUrl = frontendUrl; }
    public boolean isCookieSecure() { return cookieSecure; }
    public void setCookieSecure(boolean cookieSecure) { this.cookieSecure = cookieSecure; }
    public String getCookieSameSite() { return cookieSameSite; }
    public void setCookieSameSite(String cookieSameSite) { this.cookieSameSite = cookieSameSite; }
    public boolean isDemoMode() { return demoMode; }
    public void setDemoMode(boolean demoMode) { this.demoMode = demoMode; }
    public Jwt getJwt() { return jwt; }
    public void setJwt(Jwt jwt) { this.jwt = jwt; }
    public Biometric getBiometric() { return biometric; }
    public void setBiometric(Biometric biometric) { this.biometric = biometric; }
    public AiService getAiService() { return aiService; }
    public void setAiService(AiService aiService) { this.aiService = aiService; }
    public Llm getLlm() { return llm; }
    public void setLlm(Llm llm) { this.llm = llm; }
    public Storage getStorage() { return storage; }
    public void setStorage(Storage storage) { this.storage = storage; }
    public Mail getMail() { return mail; }
    public void setMail(Mail mail) { this.mail = mail; }

    public static class Jwt {
        private String secret;
        private long accessExpirationSeconds = 900;
        private long refreshExpirationSeconds = 604800;

        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }
        public long getAccessExpirationSeconds() { return accessExpirationSeconds; }
        public void setAccessExpirationSeconds(long accessExpirationSeconds) { this.accessExpirationSeconds = accessExpirationSeconds; }
        public long getRefreshExpirationSeconds() { return refreshExpirationSeconds; }
        public void setRefreshExpirationSeconds(long refreshExpirationSeconds) { this.refreshExpirationSeconds = refreshExpirationSeconds; }
    }

    public static class Biometric {
        private String encryptionKey;

        public String getEncryptionKey() { return encryptionKey; }
        public void setEncryptionKey(String encryptionKey) { this.encryptionKey = encryptionKey; }
    }

    public static class AiService {
        private String url = "http://localhost:8000";
        private String token;
        private int timeoutMs = 15000;

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getToken() { return token; }
        public void setToken(String token) { this.token = token; }
        public int getTimeoutMs() { return timeoutMs; }
        public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }
    }

    public static class Llm {
        private String groqApiKey = "";
        private String model = "openai/gpt-oss-20b";
        private String baseUrl = "https://api.groq.com/openai/v1";

        public String getGroqApiKey() { return groqApiKey; }
        public void setGroqApiKey(String groqApiKey) { this.groqApiKey = groqApiKey; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    }

    public static class Storage {
        private String type = "local";
        private boolean uploadsEnabled = true;
        private String path = "./storage";
        private String endpoint = "";
        private String bucket = "";
        private String region = "auto";
        private String accessKey = "";
        private String secretKey = "";

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public boolean isUploadsEnabled() { return uploadsEnabled; }
        public void setUploadsEnabled(boolean uploadsEnabled) { this.uploadsEnabled = uploadsEnabled; }
        public String getPath() { return path; }
        public void setPath(String path) { this.path = path; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getBucket() { return bucket; }
        public void setBucket(String bucket) { this.bucket = bucket; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
        public String getAccessKey() { return accessKey; }
        public void setAccessKey(String accessKey) { this.accessKey = accessKey; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
    }

    public static class Mail {
        private String from = "noreply@attendiq.local";
        private String provider = "smtp";
        private String resendApiKey = "";
        private String apiKey = "";
        private boolean enabled = false;
        private int invitationTtlMinutes = 1440;

        public String getFrom() { return from; }
        public void setFrom(String from) { this.from = from; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getResendApiKey() { return resendApiKey; }
        public void setResendApiKey(String resendApiKey) { this.resendApiKey = resendApiKey; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getInvitationTtlMinutes() { return invitationTtlMinutes; }
        public void setInvitationTtlMinutes(int invitationTtlMinutes) {
            if (invitationTtlMinutes < 15 || invitationTtlMinutes > 10080) {
                throw new IllegalArgumentException("Invitation expiration must be between 15 minutes and 7 days");
            }
            this.invitationTtlMinutes = invitationTtlMinutes;
        }
    }
}

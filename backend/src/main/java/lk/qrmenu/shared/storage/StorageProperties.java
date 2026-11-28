package lk.qrmenu.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.storage")
public class StorageProperties {

    /** LOCAL | S3 | AZURE_BLOB (D-17). */
    private String provider = "LOCAL";

    /** HMAC secret for signed LOCAL URLs. Override in prod. */
    private String signatureSecret = "change-me-local-dev-only-signature-secret";

    private Local local = new Local();
    private S3 s3 = new S3();
    private Azure azure = new Azure();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getSignatureSecret() { return signatureSecret; }
    public void setSignatureSecret(String signatureSecret) { this.signatureSecret = signatureSecret; }
    public Local getLocal() { return local; }
    public void setLocal(Local local) { this.local = local; }
    public S3 getS3() { return s3; }
    public void setS3(S3 s3) { this.s3 = s3; }
    public Azure getAzure() { return azure; }
    public void setAzure(Azure azure) { this.azure = azure; }

    public static class Local {
        private String root = "./var/storage";
        public String getRoot() { return root; }
        public void setRoot(String root) { this.root = root; }
    }

    public static class S3 {
        private String bucket;
        private String region = "us-east-1";
        private String endpoint;             // optional (MinIO)
        private String accessKey;
        private String secretKey;
        private boolean pathStyle = false;

        public String getBucket() { return bucket; }
        public void setBucket(String bucket) { this.bucket = bucket; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getAccessKey() { return accessKey; }
        public void setAccessKey(String accessKey) { this.accessKey = accessKey; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
        public boolean isPathStyle() { return pathStyle; }
        public void setPathStyle(boolean pathStyle) { this.pathStyle = pathStyle; }
    }

    public static class Azure {
        private String connectionString;
        private String container;
        public String getConnectionString() { return connectionString; }
        public void setConnectionString(String connectionString) { this.connectionString = connectionString; }
        public String getContainer() { return container; }
        public void setContainer(String container) { this.container = container; }
    }
}

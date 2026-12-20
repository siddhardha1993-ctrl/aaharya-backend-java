package com.aaharya.storage;
import java.util.UUID;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
public final class R2Storage implements AutoCloseable {
    private final S3Client client;
    private final String bucket,base;
    R2Storage(S3Client client,String bucket,String base) { this.client=client; this.bucket=bucket; this.base=base.replaceAll("/+$",""); }
    public String put(String folder,String extension,String contentType,byte[] bytes) {
        if (client==null) throw new IllegalStateException("Object storage is not configured");
        if (!folder.matches("[a-zA-Z0-9_-]+") || !extension.matches("[a-zA-Z0-9]+")) throw new IllegalArgumentException("Invalid object key");
        String key=folder+"/"+UUID.randomUUID()+"."+extension;
        client.putObject(b -> b.bucket(bucket).key(key).contentType(contentType).cacheControl("public, max-age=31536000"),RequestBody.fromBytes(bytes));
        return base+"/"+key;
    }
    public boolean delete(String url) {
        if (client==null || url==null || !url.startsWith(base+"/")) return false;
        String key=url.substring(base.length()+1);
        if (key.isBlank() || key.contains("..") || key.contains("?")) return false;
        client.deleteObject(b -> b.bucket(bucket).key(key)); return true;
    }
    public void close() { if (client!=null) client.close(); }
}

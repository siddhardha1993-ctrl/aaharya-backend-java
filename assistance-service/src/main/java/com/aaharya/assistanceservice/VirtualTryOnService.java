package com.aaharya.assistanceservice;

import com.aaharya.security.ApiError;
import com.aaharya.storage.R2Storage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.task.TaskExecutor;
import org.springframework.web.multipart.MultipartFile;

@Service
class VirtualTryOnService {
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private static final int DEFAULT_DAILY_LIMIT = 3;
    private static final int MAX_ACTIVE = 2;
    // Node containers use UTC by default; match the existing setHours(0,0,0,0) daily window.
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("UTC");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final CatalogClient catalog;
    private final VirtualTryOnProvider provider;
    private final R2Storage storage;
    private final TaskExecutor executor;

    VirtualTryOnService(JdbcTemplate db, TransactionTemplate transaction, CatalogClient catalog,
                        VirtualTryOnProvider provider, R2Storage storage,
                        @Qualifier("tryOnExecutor") TaskExecutor executor) {
        this.db=db; this.transaction=transaction; this.catalog=catalog; this.provider=provider;
        this.storage=storage; this.executor=executor;
    }

    Map<String,Object> create(Jwt jwt, String productId, MultipartFile file, String variantId) throws java.io.IOException {
        String userId=subject(jwt);
        validId(productId, "A valid productId is required");
        if (file==null || file.isEmpty()) throw ApiError.bad("A customer photo is required");
        if (file.getSize()>MAX_FILE) throw ApiError.bad("File size must be less than 5MB");
        byte[] person=file.getBytes();
        String personMime=Objects.toString(file.getContentType(), "").split(";",2)[0].toLowerCase(Locale.ROOT);
        if (!Set.of("image/jpeg","image/png","image/webp").contains(personMime)
            || !VirtualTryOnProvider.validSignature(person,personMime))
            throw ApiError.bad("Only valid JPG, PNG, and WebP images are allowed");

        Map<String,Object> product;
        try { product=catalog.product(productId); }
        catch (feign.FeignException.NotFound e) { throw new ApiError(404,"Not Found","Product not found"); }
        if (!isClothing(product)) throw ApiError.bad("AI Try On is only available for clothing products");
        String garmentUrl=garmentImage(product,variantId);
        if (garmentUrl==null) throw ApiError.bad("This product does not have an image for try-on");

        String id=objectId();
        Instant dayStart=LocalDate.now(BUSINESS_ZONE).atStartOfDay(BUSINESS_ZONE).toInstant();
        Integer dailyLimit=getDailyLimit();
        transaction.executeWithoutResult(status -> {
            db.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
                try (var statement=connection.prepareStatement("select pg_advisory_xact_lock(hashtext(?))")) {
                    statement.setString(1,userId); statement.execute();
                }
                return null;
            });
            Integer active=db.queryForObject("select count(*) from virtual_try_on_requests where user_id=? and status='PROCESSING'",Integer.class,userId);
            Integer today=db.queryForObject("select count(*) from virtual_try_on_requests where user_id=? and created_at >= ?",Integer.class,userId,dayStart);
            if (active!=null && active>=MAX_ACTIVE) throw ApiError.bad("A try-on is already in progress. Please wait.");
            if (today!=null && today>=dailyLimit) throw ApiError.bad("You have reached the AI try-on limit of "+dailyLimit+" per day. Please try again tomorrow.");
            db.update("insert into virtual_try_on_requests(id,user_id,product_id,status) values (?,?,?,'PROCESSING')",id,userId,productId);
        });
        try { executor.execute(() -> process(id,person,personMime,garmentUrl)); }
        catch (RuntimeException e) {
            db.update("update virtual_try_on_requests set status='FAILED',error_message=?,updated_at=now() where id=? and status='PROCESSING'",
                "Try-on could not be queued. Please try again.",id);
        }
        return publicRequest(find(id));
    }

    Map<String,Object> findOne(String id, Jwt jwt) {
        String user=subject(jwt); requireRequestId(id);
        Map<String,Object> row=one(id);
        if (row==null) throw new ApiError(404,"Not Found","Try-on request not found");
        if (!user.equals(row.get("user_id"))) throw ApiError.forbidden("You cannot view this try-on request");
        return publicRequest(row);
    }

    List<Map<String,Object>> completed(Jwt jwt,String productId) {
        String user=subject(jwt);
        boolean filter=productId!=null && productId.matches("[a-fA-F0-9]{24}");
        String sql="select * from virtual_try_on_requests where user_id=? and status='COMPLETED' and result_image_url is not null and result_image_url<>''"+
            (filter?" and product_id=?":"")+" order by created_at desc limit 100";
        var rows=filter?db.queryForList(sql,user,productId):db.queryForList(sql,user);
        var result=new ArrayList<Map<String,Object>>();
        for (var row:rows) {
            var item=publicRequest(row);
            Map<String,Object> product=null;
            try { product=catalog.product(Objects.toString(row.get("product_id"))); } catch (RuntimeException ignored) { }
            Map<String,Object> productInfo=product==null?null:fields("id",product.get("_id"),"name",product.get("name"),"images",stringList(product.get("images")));
            item.put("product",productInfo==null || productInfo.get("id")==null?null:productInfo);
            item.put("createdAt",row.get("created_at"));
            result.add(item);
        }
        return result;
    }

    Map<String,Object> latest(String productId,Jwt jwt) {
        String user=subject(jwt);
        if (!validIdOptional(productId)) return null;
        var rows=db.queryForList("select * from virtual_try_on_requests where user_id=? and product_id=? order by created_at desc limit 1",user,productId);
        return rows.isEmpty()?null:publicRequest(rows.getFirst());
    }

    Map<String,Object> cancel(String id,Jwt jwt) {
        String user=subject(jwt); requireRequestId(id);
        int changed=db.update("update virtual_try_on_requests set status='FAILED',error_message='Try-on stopped.',updated_at=now() where id=? and user_id=? and status='PROCESSING'",id,user);
        var row=oneForUser(id,user);
        if (row==null) throw new ApiError(404,"Not Found","Try-on request not found");
        return publicRequest(row);
    }

    void delete(String id,Jwt jwt) {
        String user=subject(jwt); requireRequestId(id);
        if (db.update("delete from virtual_try_on_requests where id=? and user_id=?",id,user)==0)
            throw new ApiError(404,"Not Found","Try-on request not found");
    }

    Map<String,Object> settings() {
        var rows=db.queryForList("select daily_limit,image_retention_hours from virtual_try_on_settings where setting_key='global'");
        if (rows.isEmpty()) return Map.of("dailyLimit",DEFAULT_DAILY_LIMIT,"imageRetentionHours",1);
        var row=rows.getFirst();
        return Map.of("dailyLimit",row.get("daily_limit"),"imageRetentionHours",row.get("image_retention_hours"));
    }

    Map<String,Object> retention() { return Map.of("imageRetentionHours",settings().get("imageRetentionHours")); }

    Map<String,Object> setDailyLimit(Object value) {
        int limit=integer(value);
        if (limit<1 || limit>100) throw ApiError.bad("dailyLimit must be a whole number between 1 and 100.");
        db.update("update virtual_try_on_settings set daily_limit=?,updated_at=now() where setting_key='global'",limit);
        return Map.of("dailyLimit",limit);
    }

    Map<String,Object> setRetention(Object value) {
        int hours=integer(value);
        if (hours<1 || hours>168) throw ApiError.bad("imageRetentionHours must be a whole number between 1 and 168 (up to 7 days).");
        db.update("update virtual_try_on_settings set image_retention_hours=?,updated_at=now() where setting_key='global'",hours);
        return Map.of("imageRetentionHours",hours);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=1800000)
    void cleanupExpiredImages() {
        Instant cutoff=Instant.now().minusSeconds(((Number)settings().get("imageRetentionHours")).longValue()*3600);
        var expired=db.queryForList("select id,result_image_url from virtual_try_on_requests where status='COMPLETED' and result_image_url is not null and updated_at<=?",cutoff);
        for (var row:expired) {
            String url=Objects.toString(row.get("result_image_url"),"");
            try {
                if (storage.delete(url)) db.update("update virtual_try_on_requests set result_image_url=null,updated_at=now() where id=? and result_image_url=?",row.get("id"),url);
            } catch (RuntimeException ignored) { /* retry on the next scheduled cleanup */ }
        }
    }

    private void process(String id,byte[] person,String personMime,String garmentUrl) {
        if (!provider.isConfigured()) { fail(id,"Virtual try-on is not configured. Set VIRTUAL_TRY_ON_SERVICE_URL on the backend."); return; }
        String uploadedUrl=null;
        try {
            var garment=download(garmentUrl);
            var image=provider.generate(person,personMime,garment.bytes(),garment.mime());
            if (!isProcessing(id)) return;
            String extension=switch(image.mimeType()) { case "image/png" -> "png"; case "image/webp" -> "webp"; default -> "jpg"; };
            uploadedUrl=storage.put("try-on-results",extension,image.mimeType(),image.bytes());
            int changed=db.update("update virtual_try_on_requests set status='COMPLETED',result_image_url=?,error_message=null,updated_at=now() where id=? and status='PROCESSING'",uploadedUrl,id);
            if (changed==0) storage.delete(uploadedUrl);
        } catch (Exception e) {
            if (uploadedUrl!=null) try { storage.delete(uploadedUrl); } catch (RuntimeException ignored) { }
            if (isProcessing(id)) fail(id,publicError(e));
        }
    }

    private record Image(byte[] bytes,String mime) {}
    private Image download(String source) throws java.io.IOException {
        URI uri;
        try { uri=URI.create(source); } catch (Exception e) { throw new java.io.IOException("Could not load the product image for try-on"); }
        if (!Set.of("http","https").contains(Objects.toString(uri.getScheme(),""))) throw new java.io.IOException("Could not load the product image for try-on");
        String host=Objects.toString(uri.getHost(),"");
        if (host.isBlank()) throw new java.io.IOException("Could not load the product image for try-on");
        if ("http".equalsIgnoreCase(uri.getScheme()) && !isLocal(host)) {
            try { uri=new URI("https",uri.getUserInfo(),uri.getHost(),uri.getPort(),uri.getPath(),uri.getQuery(),null); }
            catch (Exception e) { throw new java.io.IOException("Could not load the product image for try-on"); }
        }
        HttpURLConnection connection=(HttpURLConnection)new URL(uri.toString()).openConnection();
        connection.setConnectTimeout(10000); connection.setReadTimeout(20000); connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("Accept","image/jpeg,image/png,image/webp");
        try {
            if (connection.getResponseCode()<200 || connection.getResponseCode()>=300) throw new java.io.IOException("Could not load the product image for try-on");
            byte[] bytes;
            try (InputStream input=connection.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[8192]; int total=0,read;
                while ((read=input.read(buffer))!=-1) { total+=read; if (total>10*1024*1024) throw new java.io.IOException("Product image is too large for try-on"); output.write(buffer,0,read); }
                bytes=output.toByteArray();
            }
            String mime=detectMime(bytes);
            if (mime==null) throw new java.io.IOException("Could not load the product image for try-on");
            return new Image(bytes,mime);
        } finally { connection.disconnect(); }
    }

    private boolean isProcessing(String id) {
        Integer n=db.queryForObject("select count(*) from virtual_try_on_requests where id=? and status='PROCESSING'",Integer.class,id);
        return n!=null && n>0;
    }
    private void fail(String id,String message) {
        db.update("update virtual_try_on_requests set status='FAILED',error_message=?,updated_at=now() where id=? and status='PROCESSING'",truncate(message),id);
    }
    private String publicError(Exception error) {
        String text=Objects.toString(error.getMessage(),"Virtual try-on failed. Please try again.").replaceAll("\\s+"," ").trim();
        if (text.isBlank() || text.matches("(?is).*<!DOCTYPE html.*|.*<html[\\s>].*")) return "The try-on service is temporarily unavailable. Please try again in a minute.";
        return truncate(text);
    }
    private int getDailyLimit() { Integer limit=db.queryForObject("select daily_limit from virtual_try_on_settings where setting_key='global'",Integer.class); return limit==null?DEFAULT_DAILY_LIMIT:limit; }
    private Map<String,Object> find(String id) { return one(id); }
    private Map<String,Object> one(String id) { var rows=db.queryForList("select * from virtual_try_on_requests where id=?",id); return rows.isEmpty()?null:rows.getFirst(); }
    private Map<String,Object> oneForUser(String id,String user) { var rows=db.queryForList("select * from virtual_try_on_requests where id=? and user_id=?",id,user); return rows.isEmpty()?null:rows.getFirst(); }
    private static Map<String,Object> publicRequest(Map<String,Object> row) {
        return fields("id",row.get("id"),"productId",row.get("product_id"),"status",row.get("status"),"resultImageUrl",row.get("result_image_url"),"errorMessage",row.get("error_message"));
    }
    private static Map<String,Object> fields(Object... pairs) { var m=new LinkedHashMap<String,Object>(); for(int i=0;i+1<pairs.length;i+=2) if(pairs[i+1]!=null)m.put(pairs[i].toString(),pairs[i+1]); return m; }
    private static List<String> stringList(Object value) { if (!(value instanceof List<?> list)) return List.of(); return list.stream().filter(String.class::isInstance).map(String.class::cast).filter(s->!s.isBlank()).toList(); }
    private static boolean isClothing(Map<String,Object> product) {
        Map<String,Object> category=map(product.get("category")), sub=map(product.get("subCategory"));
        String combined=(str(category.get("name"))+" "+str(category.get("slug"))+" "+str(sub.get("name"))+" "+str(sub.get("slug"))).toLowerCase(Locale.ROOT);
        if (combined.matches("(?s).*(jewel|accessor|footwear|shoe|sandal|heel|handbag|backpack|wallet|watch|sunglass|belt|hat|gift|decor).*")) return false;
        return combined.matches("(?s).*(\\bwomen|\\bmen|\\bkids|\\bgirl|\\bboy|\\bbaby|\\binfant|cloth|apparel|wear|saree|kurta|dress|shirt|jean|trouser|top|blouse|jacket|blazer).*" );
    }
    private static String garmentImage(Map<String,Object> product,String variantId) {
        Object raw=product.get("colourVariants");
        if (raw instanceof List<?> variants) {
            Map<String,Object> selected=null,defaultVariant=null,first=null;
            for (Object value:variants) { Map<String,Object> v=map(value); if(v.isEmpty())continue; if(first==null)first=v;
                if(variantId!=null && variantId.equals(str(v.get("_id")))) selected=v;
                if(Boolean.TRUE.equals(v.get("isDefault"))) defaultVariant=v; }
            Map<String,Object> chosen=selected!=null?selected:defaultVariant!=null?defaultVariant:first;
            List<String> images=chosen==null?List.of():stringList(chosen.get("images")); if(!images.isEmpty())return images.getFirst();
        }
        List<String> images=stringList(product.get("images")); return images.isEmpty()?null:images.getFirst();
    }
    private static Map<String,Object> map(Object x) { if (!(x instanceof Map<?,?> m)) return Map.of(); var o=new LinkedHashMap<String,Object>(); m.forEach((k,v)->o.put(k.toString(),v)); return o; }
    private static String str(Object x) { return x==null?"":x.toString(); }
    private static boolean isLocal(String host) { String h=host.toLowerCase(Locale.ROOT); return h.equals("localhost")||h.equals("127.0.0.1")||h.equals("host.docker.internal")||h.equals("10.0.2.2")||h.endsWith(".local")||h.startsWith("192.168.")||h.startsWith("10.")||h.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*"); }
    private static String detectMime(byte[] b) {
        if (VirtualTryOnProvider.validSignature(b,"image/jpeg")) return "image/jpeg";
        if (VirtualTryOnProvider.validSignature(b,"image/png")) return "image/png";
        if (VirtualTryOnProvider.validSignature(b,"image/webp")) return "image/webp";
        return null;
    }
    private static String subject(Jwt jwt) { if(jwt==null || jwt.getSubject()==null || jwt.getSubject().isBlank()) throw ApiError.unauthorized("Authentication required"); return jwt.getSubject(); }
    private static boolean validIdOptional(String id) { return id!=null && id.matches("[a-fA-F0-9]{24}"); }
    private static void validId(String id,String message) { if(!validIdOptional(id)) throw ApiError.bad(message); }
    private static void requireRequestId(String id) { if(!validIdOptional(id)) throw new ApiError(404,"Not Found","Try-on request not found"); }
    private static String objectId() { byte[] b=new byte[12]; RANDOM.nextBytes(b); return HexFormat.of().formatHex(b); }
    private static int integer(Object value) { try { if(value instanceof Number n) { double d=n.doubleValue(); if(d!=Math.rint(d)) throw new NumberFormatException(); return Math.toIntExact((long)d); } return Integer.parseInt(Objects.toString(value)); } catch(Exception e) { throw ApiError.bad("Value must be a whole number."); } }
    private static String truncate(String message) { return message.length()>280?message.substring(0,280):message; }
}

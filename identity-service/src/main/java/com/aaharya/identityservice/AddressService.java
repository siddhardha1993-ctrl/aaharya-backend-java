package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import java.time.Instant;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class AddressService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ExternalIdentity external;
    private final boolean mock;
    private final SecureRandom random=new SecureRandom();
    AddressService(JdbcTemplate db,ObjectMapper json,ExternalIdentity external,@Value("${app.auth-mock}") boolean mock) {
        this.db=db; this.json=json; this.external=external; this.mock=mock;
    }
    private void lock(String key) { db.query("select pg_advisory_xact_lock(hashtext(?))",rs -> {},key); }
    private String phone(Object raw) {
        String value=Objects.toString(raw,"");
        if (!value.matches("^(?:\\+?91)?[6-9][0-9]{9}$"))
            throw ApiError.bad("Enter a valid 10-digit Indian mobile number.");
        String p=value.replaceAll("[^0-9]","");
        if (p.length()==12 && p.startsWith("91")) p=p.substring(2);
        return p;
    }
    private String hash(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Transactional
    Map<String,Object> send(String user,String raw) {
        String p=phone(raw); lock("address-otp:"+user+":"+p);
        var rows=db.queryForList("select last_sent_at from address_otp_sessions where user_id=? and phone=?",user,p);
        if (!rows.isEmpty()) {
            Instant last=((java.sql.Timestamp)rows.getFirst().get("last_sent_at")).toInstant();
            long seconds=30-java.time.Duration.between(last,Instant.now()).toSeconds();
            if (seconds>0) throw new ApiError(429,"Too Many Requests","Please wait "+seconds+"s before requesting another OTP.");
        }
        String otp=Integer.toString(100000+random.nextInt(900000));
        if (!mock) external.sendOtp(p,otp);
        db.update("insert into address_otp_sessions(user_id,phone,otp_hash,expires_at,last_sent_at,attempts) values (?,?,?,now()+interval '2 minutes',now(),0) on conflict(user_id,phone) do update set otp_hash=excluded.otp_hash,expires_at=excluded.expires_at,last_sent_at=excluded.last_sent_at,verified_at=null,attempts=0",user,p,hash(otp));
        var out=new LinkedHashMap<String,Object>(); out.put("message","Verification OTP sent successfully.");
        out.put("phone",p); out.put("expiresIn",120); out.put("mock",mock); if (mock) out.put("otp",otp);
        return out;
    }
    @Transactional(noRollbackFor=ApiError.class)
    Map<String,Object> verify(String user,String raw,String otp) {
        String p=phone(raw); lock("address-otp:"+user+":"+p);
        var rows=db.queryForList("select * from address_otp_sessions where user_id=? and phone=?",user,p);
        if (rows.isEmpty()) throw ApiError.unauthorized("OTP not found. Please request a new one.");
        var r=rows.getFirst();
        Instant expires=((java.sql.Timestamp)r.get("expires_at")).toInstant();
        if (expires.isBefore(Instant.now())) {
            db.update("delete from address_otp_sessions where user_id=? and phone=?",user,p);
            throw ApiError.unauthorized("OTP expired. Please request a new one.");
        }
        if (r.get("verified_at")!=null) return Map.of("verified",true,"phone",p,"validFor",Math.max(0,expires.getEpochSecond()-Instant.now().getEpochSecond()));
        if (((Number)r.get("attempts")).intValue()>=5) {
            db.update("delete from address_otp_sessions where user_id=? and phone=?",user,p);
            throw new ApiError(429,"Too Many Requests","Too many invalid attempts. Please request a new OTP.");
        }
        if (!Objects.equals(hash(Objects.toString(otp,"").trim()),r.get("otp_hash"))) {
            db.update("update address_otp_sessions set attempts=attempts+1 where user_id=? and phone=?",user,p);
            throw ApiError.unauthorized("Invalid OTP.");
        }
        db.update("update address_otp_sessions set verified_at=now(),expires_at=now()+interval '15 minutes' where user_id=? and phone=?",user,p);
        return Map.of("verified",true,"phone",p,"validFor",900);
    }
    private Instant verified(String user,String phone) {
        var rows=db.queryForList("select verified_at from address_otp_sessions where user_id=? and phone=? and verified_at is not null and expires_at>now()",user,phone);
        if (rows.isEmpty()) throw ApiError.bad("Verify this mobile number with OTP before saving the address.");
        return ((java.sql.Timestamp)rows.getFirst().get("verified_at")).toInstant();
    }
    @SuppressWarnings("unchecked")
    private Map<String,Object> view(Map<String,Object> row) {
        var d=new LinkedHashMap<String,Object>(json.readValue(row.get("data").toString(),Map.class));
        d.put("_id",row.get("id")); d.put("userId",row.get("user_id")); d.put("isDefault",row.get("is_default"));
        d.put("createdAt",row.get("created_at")); d.put("updatedAt",row.get("updated_at")); return d;
    }
    Map<String,Object> one(String id,String user) {
        var rows=db.queryForList("select * from addresses where id=?",id);
        if (rows.isEmpty()) throw new ApiError(404,"Not Found","Address with ID "+id+" not found");
        if (!user.equals(rows.getFirst().get("user_id"))) throw ApiError.forbidden("You can only access your own addresses");
        return view(rows.getFirst());
    }
    List<Map<String,Object>> list(String user,boolean onlyDefault) {
        return db.queryForList("select * from addresses where user_id=?"+(onlyDefault ? " and is_default" : "")+" order by created_at",user)
            .stream().map(this::view).toList();
    }
    @Transactional
    Map<String,Object> save(String id,String user,Map<String,Object> input) {
        lock("addresses:"+user);
        Set<String> allowed=Set.of("userId","name","address","phone","pincode","locality","city","state","latitude","longitude","isDefault");
        for (String k:input.keySet()) if (!allowed.contains(k)) throw ApiError.bad("property "+k+" should not exist");
        for (String field:List.of("userId","name","address","pincode","locality","city","state")) {
            Object value=input.get(field);
            if (value!=null && !(value instanceof String)) throw ApiError.bad(field+" must be a string");
        }
        for (String field:List.of("latitude","longitude")) {
            Object value=input.get(field);
            if (value!=null && !(value instanceof Number)) throw ApiError.bad(field+" must be a number");
        }
        if (input.get("isDefault")!=null && !(input.get("isDefault") instanceof Boolean))
            throw ApiError.bad("isDefault must be a boolean value");
        if (input.containsKey("phone") && input.get("phone")!=null && !(input.get("phone") instanceof String))
            throw ApiError.bad("phone must be a string");
        var data=new LinkedHashMap<String,Object>();
        if (id!=null) data.putAll(one(id,user));
        data.putAll(input);
        for (String key:List.of("_id","userId","createdAt","updatedAt","isDefault")) data.remove(key);
        if (!(data.get("name") instanceof String name) || name.isEmpty() ||
            !(data.get("address") instanceof String address) || address.isEmpty())
            throw ApiError.bad("name and address are required");
        String p=phone(data.get("phone"));
        Instant verified=verified(user,p);
        data.put("phone",p); data.put("phoneVerified",true); data.put("phoneVerifiedAt",verified.toString());
        boolean def=Boolean.TRUE.equals(input.get("isDefault")) || id!=null && !input.containsKey("isDefault") && Boolean.TRUE.equals(one(id,user).get("isDefault"));
        if (def) db.update("update addresses set is_default=false,updated_at=now() where user_id=? and is_default",user);
        if (id==null) {
            id=Ids.create();
            db.update("insert into addresses(id,user_id,data,is_default,created_at,updated_at) values (?,?,cast(? as jsonb),?,now(),now())",
                id,user,json.writeValueAsString(data),def);
        } else db.update("update addresses set data=cast(? as jsonb),is_default=?,updated_at=now() where id=? and user_id=?",
            json.writeValueAsString(data),def,id,user);
        return one(id,user);
    }
    @Transactional
    Map<String,Object> setDefault(String id,String user) {
        lock("addresses:"+user); one(id,user);
        db.update("update addresses set is_default=false,updated_at=now() where user_id=? and is_default",user);
        db.update("update addresses set is_default=true,updated_at=now() where id=? and user_id=?",id,user);
        return one(id,user);
    }
    @Transactional
    Map<String,Object> delete(String id,String user) {
        lock("addresses:"+user); one(id,user); db.update("delete from addresses where id=? and user_id=?",id,user);
        return Map.of("message","Address deleted successfully");
    }
}

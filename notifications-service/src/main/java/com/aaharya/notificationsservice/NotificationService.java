package com.aaharya.notificationsservice;

import com.aaharya.security.ApiError;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class NotificationService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final IdentityClient identity;
    private final String serviceToken;
    private static final SecureRandom RANDOM=new SecureRandom();
    NotificationService(JdbcTemplate db,ObjectMapper json,IdentityClient identity,
                        @Value("${app.service-token}") String serviceToken) {
        this.db=db; this.json=json; this.identity=identity; this.serviceToken=serviceToken;
    }
    static String id() { byte[] b=new byte[12]; RANDOM.nextBytes(b); return HexFormat.of().formatHex(b); }
    static void user(String id) {
        if (id==null || !id.matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid user");
    }
    @Transactional
    Map<String,Object> token(String user,String token,boolean remove) {
        user(user);
        if (token==null || token.length()<20) throw ApiError.bad("Invalid FCM token");
        if (remove) db.update("delete from device_tokens where user_id=? and token=?",user,token);
        else {
            if (!Boolean.TRUE.equals(identity.exists(user,serviceToken).get("exists")))
                throw new ApiError(404,"Not Found","User not found");
            db.update("insert into device_tokens(user_id,token) values (?,?) on conflict do nothing",user,token);
        }
        return Map.of("ok",true);
    }
    Map<String,Object> view(Map<String,Object> r) {
        var m=new LinkedHashMap<String,Object>();
        m.put("_id",r.get("id")); m.put("user",r.get("user_id"));
        for (String k:List.of("title","body","type","read")) m.put(k,r.get(k));
        if (r.get("order_id")!=null) m.put("orderId",r.get("order_id"));
        if (r.get("product_id")!=null) m.put("productId",r.get("product_id"));
        m.put("data",json.readValue(r.get("data_json").toString(),Map.class));
        m.put("createdAt",r.get("created_at")); m.put("updatedAt",r.get("updated_at")); return m;
    }
    List<Map<String,Object>> list(String user) {
        user(user);
        return db.queryForList("select *,data::text as data_json from notifications where user_id=? order by created_at desc",user)
            .stream().map(this::view).toList();
    }
    Map<String,Object> count(String user) {
        user(user);
        return Map.of("count",db.queryForObject("select count(*) from notifications where user_id=? and not read",Long.class,user));
    }
    @Transactional
    Map<String,Object> read(String user,String id) {
        user(user);
        if (id==null) {
            db.update("update notifications set read=true,updated_at=now() where user_id=? and not read",user);
            return Map.of("ok",true);
        }
        int n=db.update("update notifications set read=true,updated_at=now() where user_id=? and id=?",user,id);
        if (n==0) throw new ApiError(404,"Not Found","Notification not found");
        return view(db.queryForMap("select *,data::text as data_json from notifications where user_id=? and id=?",user,id));
    }
    @Transactional
    void create(String event,String user,String title,String body,String type,String order,String product,Map<String,String> data) {
        user(user);
        String id=id();
        int inserted=db.update("""
            insert into notifications(id,user_id,title,body,type,order_id,product_id,data,source_event)
            values (?,?,?,?,?,?,?,cast(? as jsonb),?) on conflict(source_event) do nothing
            """,id,user,title,body,type,order,product,json.writeValueAsString(data),event);
        if (inserted==1) db.update("""
            insert into push_deliveries(notification_id,token) select ?,token from device_tokens where user_id=?
            """,id,user);
    }
}

package com.aaharya.notificationsservice;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.*;
import com.google.firebase.messaging.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
class PushDelivery {
    private static final Logger LOG=LoggerFactory.getLogger(PushDelivery.class);
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final FirebaseMessaging firebase;
    PushDelivery(JdbcTemplate db,ObjectMapper json,@Value("$" + "{app.firebase-credentials:}") String credentials,
                 @Value("$" + "{app.firebase-credentials-path:}") String path) throws IOException {
        this.db=db; this.json=json;
        if (credentials.isBlank() && path.isBlank()) { firebase=null; return; }
        try (InputStream in=credentials.isBlank()?Files.newInputStream(Path.of(path)):
                new ByteArrayInputStream(credentials.getBytes(StandardCharsets.UTF_8))) {
            var options=FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(in)).build();
            firebase=FirebaseMessaging.getInstance(FirebaseApp.initializeApp(options,"notifications"));
        }
    }
    @Scheduled(fixedDelayString="$" + "{app.push-delay-ms:5000}")
    @Transactional
    void deliver() {
        if (firebase==null) return;
        var rows=db.queryForList("""
            select p.id,p.token,n.title,n.body,n.data::text as data_json
            from push_deliveries p join notifications n on n.id=p.notification_id
            where p.sent_at is null and p.available_at<=now() order by p.id limit 20 for update of p skip locked
            """);
        for (var row:rows) {
            long id=((Number)row.get("id")).longValue();
            String token=row.get("token").toString();
            try {
                Map<String,String> data=json.readValue(row.get("data_json").toString(),Map.class);
                var message=Message.builder().setToken(token)
                    .setNotification(Notification.builder().setTitle(row.get("title").toString()).setBody(row.get("body").toString()).build())
                    .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH)
                        .setNotification(AndroidNotification.builder().setSound("default").build()).build())
                    .putAllData(data).build();
                firebase.send(message);
                db.update("update push_deliveries set sent_at=now() where id=?",id);
            } catch (FirebaseMessagingException e) {
                if (e.getMessagingErrorCode()==MessagingErrorCode.UNREGISTERED) {
                    db.update("delete from device_tokens where token=?",token);
                    db.update("update push_deliveries set sent_at=now() where id=?",id);
                } else retry(id);
            } catch (RuntimeException e) { retry(id); }
        }
    }
    private void retry(long id) {
        db.update("""
            update push_deliveries set attempts=attempts+1,
            available_at=now()+least(300,power(2,least(attempts,8))) * interval '1 second' where id=?
            """,id);
        LOG.warn("Push delivery {} will be retried",id);
    }
}

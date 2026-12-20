package com.aaharya.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;

@Component
public class OutboxPublisher {
    private final JdbcTemplate db;
    private final RabbitTemplate rabbit;
    public OutboxPublisher(JdbcTemplate db,RabbitTemplate rabbit) { this.db=db; this.rabbit=rabbit; }
    @Scheduled(fixedDelayString="${app.outbox-delay-ms:1000}")
    @Transactional
    public void publish() {
        var rows=db.queryForList("select id,routing_key,body::text as body from outbox_events where sent_at is null and available_at<=now() order by available_at limit 50 for update skip locked");
        for (var row:rows) {
            try {
                var props=new MessageProperties();
                props.setContentType("application/json"); props.setMessageId(row.get("id").toString());
                var message=new Message(row.get("body").toString().getBytes(StandardCharsets.UTF_8),props);
                rabbit.invoke(ops -> {
                    ops.send("aaharya.events",row.get("routing_key").toString(),message);
                    ops.waitForConfirmsOrDie(5000);
                    return null;
                });
                db.update("update outbox_events set sent_at=now() where id=?",row.get("id"));
            } catch (RuntimeException e) {
                db.update("update outbox_events set attempts=attempts+1, available_at=now()+least(300, power(2,least(attempts,8))) * interval '1 second' where id=?",row.get("id"));
            }
        }
    }
}

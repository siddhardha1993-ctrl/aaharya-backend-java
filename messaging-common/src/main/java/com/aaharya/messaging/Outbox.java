package com.aaharya.messaging;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class Outbox {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public Outbox(JdbcTemplate db,ObjectMapper json) { this.db=db; this.json=json; }
    public void append(String type,String aggregate,String correlation,String causation,Map<String,?> payload) {
        String id=UUID.randomUUID().toString();
        var event=new LinkedHashMap<String,Object>();
        event.put("eventId",id); event.put("type",type); event.put("version",1);
        event.put("aggregateId",aggregate); event.put("correlationId",correlation);
        event.put("causationId",causation); event.put("occurredAt",Instant.now().toString()); event.put("payload",payload);
        db.update("insert into outbox_events(id, routing_key, body, available_at) values (?,?,cast(? as jsonb),now())",
            id,type,json.writeValueAsString(event));
    }
}

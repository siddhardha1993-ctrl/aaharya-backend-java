package com.aaharya.supportservice;

import com.aaharya.security.ApiError;
import com.aaharya.messaging.Outbox;
import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Service
class SupportService {
    static final Set<String> CATEGORIES=Set.of("ORDER","PAYMENT","DELIVERY","CANCELLATION","REFUND","PRODUCT","PRODUCT_QUALITY","ACCOUNT","TECHNICAL","GENERAL","OTHER");
    static final Map<String,Set<String>> TRANSITIONS=Map.of(
        "WAITING_FOR_CUSTOMER",Set.of("CLOSED","OPEN","ESCALATED","WAITING_FOR_CUSTOMER_RESPONSE"),
        "OPEN",Set.of("ASSIGNED","IN_PROGRESS","WAITING_FOR_CUSTOMER_RESPONSE","ESCALATED","RESOLVED","CLOSED"),
        "ASSIGNED",Set.of("IN_PROGRESS","OPEN","WAITING_FOR_CUSTOMER_RESPONSE","ESCALATED","RESOLVED","CLOSED"),
        "IN_PROGRESS",Set.of("ASSIGNED","WAITING_FOR_CUSTOMER_RESPONSE","ESCALATED","RESOLVED","CLOSED"),
        "WAITING_FOR_CUSTOMER_RESPONSE",Set.of("IN_PROGRESS","OPEN","ESCALATED","RESOLVED","CLOSED"),
        "ESCALATED",Set.of("ASSIGNED","IN_PROGRESS","WAITING_FOR_CUSTOMER_RESPONSE","RESOLVED","CLOSED"),
        "RESOLVED",Set.of("CLOSED","OPEN"),"CLOSED",Set.of("OPEN"));
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final IdentityClient identity;
    private final OrderClient orders;
    private final CatalogClient catalog;
    private final Outbox outbox;
    private final String token,aiUrl,aiToken;
    SupportService(JdbcTemplate db,ObjectMapper json,IdentityClient identity,OrderClient orders,CatalogClient catalog,
        Outbox outbox,@Value("$" + "{app.service-token}") String token,@Value("$" + "{app.chatbot-url}") String aiUrl,
        @Value("$" + "{app.chatbot-token}") String aiToken) {
        this.db=db; this.json=json; this.identity=identity; this.orders=orders; this.catalog=catalog;
        this.outbox=outbox; this.token=token; this.aiUrl=aiUrl; this.aiToken=aiToken;
    }
    record Create(String subject,String description,String category,String orderId,String productId) {}
    record Reply(String message,Boolean internal) {}
    record Resolution(Boolean resolved) {}
    record Update(String status,String assigneeId) {}
    static String role(Jwt jwt) { return Objects.toString(jwt.getClaimAsString("role"),""); }
    static boolean admin(Jwt jwt) { return Set.of("admin","superadmin").contains(role(jwt)); }
    static void customer(Jwt jwt) { if (!"customer".equals(role(jwt))) throw ApiError.forbidden("Customer account required"); }
    static void requireAdmin(Jwt jwt) { if (!admin(jwt)) throw ApiError.forbidden("Access denied"); }
    static void id(String id) { if (id==null || !id.matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid ID"); }
    static String id() { return UUID.randomUUID().toString().replace("-","").substring(0,24); }
    static String reference() {
        byte[] b=new byte[4]; new SecureRandom().nextBytes(b);
        return "VM-"+LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE)+"-"+HexFormat.of().withUpperCase().formatHex(b);
    }
    Map<String,Object> classify(Create c) {
        if (!aiUrl.isBlank() && !aiToken.isBlank()) try {
            var body=new LinkedHashMap<String,Object>(); body.put("subject",c.subject()); body.put("description",c.description());
            if (c.category()!=null) body.put("selected_category",c.category());
            var factory=new org.springframework.http.client.SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(5000); factory.setReadTimeout(15000);
            Map<?,?> r=RestClient.builder().requestFactory(factory).build().post()
                .uri(aiUrl.replaceAll("/+$","")+"/api/chatbot/support/classify").header("X-Chatbot-Service-Token",aiToken)
                .body(body).retrieve().body(Map.class);
            if (r!=null && CATEGORIES.contains(r.get("category")) && Set.of("LOW","MEDIUM","HIGH","URGENT").contains(r.get("priority"))
                && r.get("confidence") instanceof Number confidence) {
                var result=new LinkedHashMap<String,Object>();
                result.put("category",r.get("category")); result.put("priority",r.get("priority"));
                result.put("aiConfidence",Math.max(0,Math.min(1,confidence.doubleValue())));
                result.put("aiIntent",Objects.toString(r.get("intent"),"UNCERTAIN"));
                result.put("aiReason",Objects.toString(r.get("reason"),"Human review required"));
                result.put("safeAnswer", "AI_RESOLVABLE".equals(r.get("resolution_type")) &&
                    Boolean.FALSE.equals(r.get("human_intervention_required")) && confidence.doubleValue()>=0.75);
                return result;
            }
        } catch (RuntimeException ignored) { }
        String text=(c.subject()+" "+c.description()).toLowerCase(Locale.ROOT);
        String cat=text.matches(".*(fraud|payment|charged|transaction).*")?"PAYMENT":
            text.contains("refund")?"REFUND":text.matches(".*(damaged|defect|quality).*")?"PRODUCT_QUALITY":
            text.matches(".*(delivery|tracking|courier).*")?"DELIVERY":text.contains("cancel")?"CANCELLATION":
            c.category()==null?"OTHER":c.category();
        return Map.of("category",cat,"priority",text.matches(".*(fraud|suspicious|security).*")?"URGENT":"MEDIUM",
            "aiConfidence",0,"aiIntent","UNCERTAIN","aiReason","Classification unavailable; human review required");
    }
    @Transactional
    Map<String,Object> create(Create c,Jwt jwt) {
        customer(jwt); id(jwt.getSubject());
        if (c.subject()==null || c.subject().trim().length()<3 || c.subject().length()>160 ||
            c.description()==null || c.description().trim().length()<10 || c.description().length()>5000)
            throw ApiError.bad("Invalid subject or description");
        if (c.category()!=null && !CATEGORIES.contains(c.category())) throw ApiError.bad("Invalid category");
        Map<String,Object> order=null, product=null;
        if (c.orderId()!=null) {
            id(c.orderId()); Map<String,Object> o;
            try { o=orders.order(c.orderId(),token); } catch (feign.FeignException.NotFound e) { throw new ApiError(404,"Not Found","Order not found"); }
            order=o;
            if (!jwt.getSubject().equals(o.get("customer"))) throw new ApiError(404,"Not Found","Order not found");
        }
        if (c.productId()!=null) { id(c.productId()); product=catalog.product(c.productId(),token); }
        var classification=classify(c);
        String category=classification.get("category").toString(), id=id(), ref=reference();
        var data=new LinkedHashMap<>(classification);
        data.put("subject",c.subject().trim()); data.put("description",c.description().trim());
        String answer="";
        String text=(c.subject()+" "+c.description()).toLowerCase(Locale.ROOT);
        boolean sensitive=text.matches(".*(fraud|suspicious|unauthorized|unauthorised|hacked|security breach|deducted|charged|refund not|wrong product|damaged|defective|not received|cancel my order).*");
        if (Boolean.TRUE.equals(classification.get("safeAnswer")) && !sensitive) {
            String intent=classification.get("aiIntent").toString().toUpperCase(Locale.ROOT);
            if (Set.of("ACCOUNT_CREATION","CREATE_ACCOUNT").contains(intent))
                answer="Select Sign up in the Vastramira app or website and follow the steps to create your account.";
            else if (Set.of("PROFILE_UPDATE","UPDATE_PROFILE").contains(intent))
                answer="Sign in and open Profile to update your account details.";
            else if (Set.of("CONTACT_SUPPORT","SUPPORT_CONTACT").contains(intent))
                answer="You can reply to this ticket here or email support@vastramira.store.";
            else if (Set.of("ORDER_TRACKING","FETCH_ORDER_DETAILS").contains(intent) && order!=null)
                answer="Your order is currently "+Objects.toString(order.get("status")).replace('_',' ')+". You can also view updates in My Orders.";
            else if (Set.of("PRODUCT_PRICE","PRODUCT_PRICE_QUERY","PRICE_CHECK").contains(intent) && product!=null) {
                Object price=product.get("salePrice")!=null?product.get("salePrice"):product.get("price");
                if (price instanceof Number n && n.doubleValue()>0)
                    answer=Objects.toString(product.get("name"),"This product")+" is currently listed at ₹"+price+". The product page shows the latest listing.";
            }
        }
        data.remove("safeAnswer");
        data.put("resolutionType",answer.isEmpty()?"HUMAN_REQUIRED":"AI_RESOLVABLE"); data.put("aiResolved",false); data.put("team",team(category));
        if (c.orderId()!=null) data.put("order",c.orderId());
        if (c.productId()!=null) data.put("product",c.productId());
        data.put("messages",answer.isEmpty()?new ArrayList<>():List.of(Map.of("authorName","Vastramira Assistant",
            "authorRole","AI","body",answer,"internal",false,"createdAt",Instant.now().toString())));
        data.put("activity",List.of(Map.of("type","created","actorId",jwt.getSubject(),"details","Support request created","customerVisible",true,"createdAt",Instant.now().toString())));
        db.update("insert into support_tickets(id,reference,customer_id,status,category,priority,data) values (?,?,?,?,?,?,cast(? as jsonb))",
            id,ref,jwt.getSubject(),answer.isEmpty()?"OPEN":"WAITING_FOR_CUSTOMER",category,classification.get("priority"),json.writeValueAsString(data));
        if (answer.isEmpty()) notifyTeam(id,ref,"New support ticket needs review");
        return get(id,jwt,false);
    }
    static String team(String c) {
        return switch(c) {
            case "ORDER","CANCELLATION" -> "order_support"; case "PAYMENT","REFUND" -> "payment_support";
            case "DELIVERY" -> "delivery_support"; case "PRODUCT","PRODUCT_QUALITY" -> "product_support";
            case "ACCOUNT" -> "account_support"; case "TECHNICAL" -> "technical_support"; default -> "customer_support";
        };
    }
    void notifyTeam(String id,String ref,String title) {
        for (var u:identity.team(token)) notifyUser(id,u.get("id").toString(),ref,title);
    }
    void notifyUser(String ticket,String user,String ref,String title) {
        outbox.append("notification.requested",ticket,ticket,null,Map.of("userId",user,"title",title,
            "body","Support ticket "+ref+" has an update.","type","support_ticket",
            "data",Map.of("type","support_ticket","ticketId",ref,"route","/support?ticket="+ref)));
    }
    Map<String,Object> row(String id,boolean lock) {
        id(id);
        var rows=db.queryForList("select *,data::text as data_json from support_tickets where id=?"+(lock?" for update":""),id);
        if (rows.isEmpty()) throw new ApiError(404,"Not Found","Support ticket not found");
        return rows.getFirst();
    }
    void access(Map<String,Object> r,Jwt jwt) {
        if (!admin(jwt) && !Objects.equals(r.get("customer_id"),jwt.getSubject())) throw ApiError.forbidden("Access denied");
    }
    Map<String,Object> data(Map<String,Object> r) { return json.readValue(r.get("data_json").toString(),LinkedHashMap.class); }
    Map<String,Object> view(Map<String,Object> r,boolean privateView) {
        var m=data(r); m.put("_id",r.get("id")); m.put("ticketId",r.get("reference")); m.put("customer",r.get("customer_id"));
        m.put("status",r.get("status")); m.put("category",r.get("category")); m.put("priority",r.get("priority"));
        m.put("createdAt",r.get("created_at")); m.put("updatedAt",r.get("updated_at"));
        if (!privateView) {
            m.remove("aiReason");
            if (m.get("messages") instanceof List<?> list) m.put("messages",list.stream().filter(x -> x instanceof Map<?,?> v && !Boolean.TRUE.equals(v.get("internal"))).toList());
            if (m.get("activity") instanceof List<?> list) m.put("activity",list.stream().filter(x -> x instanceof Map<?,?> v && Boolean.TRUE.equals(v.get("customerVisible"))).toList());
        }
        m.put("attachments",db.queryForList("select id from support_attachments where ticket_id=? order by created_at",r.get("id")).stream()
            .map(a -> Map.of("id",a.get("id"),"url","/support/tickets/"+r.get("id")+"/attachments/"+a.get("id"))).toList());
        return m;
    }
    Map<String,Object> get(String id,Jwt jwt,boolean adminOnly) {
        if (adminOnly) requireAdmin(jwt);
        var r=row(id,false); access(r,jwt); return view(r,adminOnly);
    }
    List<Map<String,Object>> mine(Jwt jwt) {
        customer(jwt);
        return db.queryForList("select *,data::text as data_json from support_tickets where customer_id=? order by updated_at desc limit 100",jwt.getSubject())
            .stream().map(r -> view(r,false)).toList();
    }
    void save(String id,Map<String,Object> data,String status) {
        db.update("update support_tickets set data=cast(? as jsonb),status=?,updated_at=now() where id=?",json.writeValueAsString(data),status,id);
    }
    void append(Map<String,Object> data,String key,Map<String,Object> item) {
        var list=new ArrayList<Object>((List<?>)data.getOrDefault(key,List.of())); list.add(item); data.put(key,list);
    }
    @Transactional
    Map<String,Object> message(String id,Reply reply,Jwt jwt,boolean agent) {
        if (agent) requireAdmin(jwt); else customer(jwt);
        if (reply.message()==null || reply.message().isBlank() || reply.message().length()>5000) throw ApiError.bad("Invalid message");
        boolean internal=Boolean.TRUE.equals(reply.internal());
        if (!agent && internal) throw ApiError.bad("Customers cannot add internal notes");
        var r=row(id,true); access(r,jwt); var d=data(r);
        var u=identity.user(jwt.getSubject(),token);
        append(d,"messages",Map.of("authorId",jwt.getSubject(),"authorName",Objects.toString(u.get("name"),agent?"Support":"Customer"),
            "authorRole",agent?"AGENT":"CUSTOMER","body",reply.message().trim(),"internal",internal,"createdAt",Instant.now().toString()));
        String status=r.get("status").toString();
        if (!agent && Set.of("CLOSED","RESOLVED","WAITING_FOR_CUSTOMER","WAITING_FOR_CUSTOMER_RESPONSE").contains(status)) status="OPEN";
        if (agent && !internal && !Set.of("CLOSED","RESOLVED").contains(status)) status="WAITING_FOR_CUSTOMER_RESPONSE";
        append(d,"activity",Map.of("type",agent?"agent_reply":"customer_message","actorId",jwt.getSubject(),
            "details","Message added","customerVisible",!internal,"createdAt",Instant.now().toString()));
        save(id,d,status);
        if (agent && !internal) notifyUser(id,r.get("customer_id").toString(),r.get("reference").toString(),"Support replied to your ticket");
        if (!agent) notifyTeam(id,r.get("reference").toString(),"Customer replied to a support ticket");
        return get(id,jwt,agent);
    }
    @Transactional
    Map<String,Object> resolution(String id,Resolution input,Jwt jwt) {
        customer(jwt); var r=row(id,true); access(r,jwt);
        if (!"WAITING_FOR_CUSTOMER".equals(r.get("status")) || input.resolved()==null) throw ApiError.bad("Ticket is not waiting for resolution");
        var d=data(r); d.put("aiResolved",input.resolved());
        if (input.resolved()) { d.put("resolvedAt",Instant.now().toString()); d.put("closedAt",Instant.now().toString()); }
        else { d.put("resolutionType","HUMAN_REQUIRED"); notifyTeam(id,r.get("reference").toString(),"Customer requested a support agent"); }
        save(id,d,input.resolved()?"CLOSED":"OPEN"); return get(id,jwt,false);
    }
    @Transactional
    Map<String,Object> update(String id,Update input,Jwt jwt) {
        requireAdmin(jwt); var r=row(id,true); var d=data(r); String status=r.get("status").toString();
        if (input.status()!=null && !input.status().equals(status)) {
            if (!TRANSITIONS.getOrDefault(status,Set.of()).contains(input.status())) throw ApiError.bad("Invalid status transition");
            status=input.status();
            append(d,"activity",Map.of("type","status_changed","details","Status changed to "+status,"customerVisible",true,"createdAt",Instant.now().toString()));
        }
        if (input.assigneeId()!=null) {
            id(input.assigneeId()); var u=identity.user(input.assigneeId(),token);
            if (!Boolean.TRUE.equals(u.get("active")) || !Set.of("admin","superadmin").contains(u.get("role")) || Set.of("CLOSED","RESOLVED").contains(status))
                throw ApiError.bad("Assignee must be an active administrator on an open ticket");
            d.put("assignee",input.assigneeId()); if (Set.of("OPEN","ESCALATED").contains(status)) status="ASSIGNED";
        }
        save(id,d,status); return get(id,jwt,true);
    }
    Map<String,Object> adminList(Jwt jwt,Map<String,String> q) {
        requireAdmin(jwt);
        int page=Math.max(1,Integer.parseInt(q.getOrDefault("page","1"))),limit=Math.min(100,Math.max(1,Integer.parseInt(q.getOrDefault("limit","25"))));
        var where=new StringBuilder(" where 1=1"); var args=new ArrayList<Object>();
        for (String k:List.of("category","priority","status")) if (q.containsKey(k)) { where.append(" and ").append(k).append("=?"); args.add(q.get(k)); }
        if (q.containsKey("search")) { where.append(" and (reference ilike ? or data->>'subject' ilike ?)"); String search="%"+q.get("search")+"%"; args.add(search); args.add(search); }
        Long total=db.queryForObject("select count(*) from support_tickets"+where,Long.class,args.toArray());
        args.add(limit); args.add((page-1)*limit);
        var rows=db.queryForList("select *,data::text as data_json from support_tickets"+where+" order by updated_at desc limit ? offset ?",args.toArray());
        return Map.of("items",rows.stream().map(r -> view(r,true)).toList(),"total",total,"page",page,"limit",limit);
    }
    Map<String,Object> dashboard(Jwt jwt) {
        requireAdmin(jwt);
        var result=new LinkedHashMap<String,Object>();
        result.put("total",db.queryForObject("select count(*) from support_tickets",Long.class));
        db.queryForList("select status,count(*) as n from support_tickets group by status")
            .forEach(r -> result.put(r.get("status").toString(),r.get("n")));
        return result;
    }
    @Transactional
    Map<String,Object> upload(String id,Jwt jwt,org.springframework.web.multipart.MultipartFile[] files) {
        var r=row(id,true); access(r,jwt);
        if (files==null || files.length==0 || files.length>3) throw ApiError.bad("Provide up to 3 files");
        for (var file:files) try {
            byte[] b=file.getBytes(); String type=Objects.toString(file.getContentType(),"");
            boolean valid=switch(type) {
                case "image/jpeg" -> b.length>=3 && b[0]==(byte)0xff && b[1]==(byte)0xd8 && b[2]==(byte)0xff;
                case "image/png" -> b.length>=8 && Arrays.equals(Arrays.copyOf(b,8),new byte[]{(byte)137,80,78,71,13,10,26,10});
                case "image/webp" -> b.length>=12 && new String(b,0,4).equals("RIFF") && new String(b,8,4).equals("WEBP");
                case "application/pdf" -> b.length>=5 && new String(b,0,5).equals("%PDF-"); default -> false;
            };
            if (!valid || b.length>5*1024*1024) throw ApiError.bad("Invalid attachment");
            String name=Objects.toString(file.getOriginalFilename(),"attachment").replaceAll("[^a-zA-Z0-9._-]","_");
            db.update("insert into support_attachments(id,ticket_id,filename,content_type,data) values (?,?,?,?,?)",id(),id,name.substring(0,Math.min(name.length(),180)),type,b);
        } catch (java.io.IOException e) { throw ApiError.bad("Unable to read attachment"); }
        return get(id,jwt,admin(jwt));
    }
    Map<String,Object> attachment(String id,String attachment,Jwt jwt) {
        var r=row(id,false); access(r,jwt); id(attachment);
        var rows=db.queryForList("select filename,content_type,data from support_attachments where ticket_id=? and id=?",id,attachment);
        if (rows.isEmpty()) throw new ApiError(404,"Not Found","Attachment not found");
        return rows.getFirst();
    }
    List<Map<String,Object>> team() { return identity.team(token); }
}

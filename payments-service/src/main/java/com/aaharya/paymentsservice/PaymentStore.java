package com.aaharya.paymentsservice;

import com.aaharya.messaging.Outbox;
import com.aaharya.security.ApiError;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class PaymentStore {
    private final PaymentRepository payments;
    private final PaymentSettingsRepository settings;
    private final JdbcTemplate db;
    private final Outbox outbox;
    private final ObjectMapper json;
    PaymentStore(PaymentRepository payments,PaymentSettingsRepository settings,JdbcTemplate db,Outbox outbox,ObjectMapper json) {
        this.payments=payments; this.settings=settings; this.db=db; this.outbox=outbox; this.json=json;
    }
    private void lock(String key) { db.query("select pg_advisory_xact_lock(hashtext(?))",rs -> {},key); }
    @Transactional
    void lockRefund(String id) { lock("cashfree-refund:"+id); }
    @Transactional(readOnly=true)
    Map<String,Object> existingRefund(String id) {
        var rows=db.query("select gateway_id,amount,status,raw_response from payment_refunds where refund_id=?",(rs,n)->{
            var result=new LinkedHashMap<String,Object>(); result.put("gatewayId",rs.getString("gateway_id")); result.put("amount",rs.getBigDecimal("amount"));
            result.put("status",rs.getString("status")); Object raw=rs.getObject("raw_response");
            if(raw!=null) try { result.put("raw",json.readValue(raw.toString(),Map.class)); } catch(Exception ignored) { }
            return result;
        },id);
        return rows.isEmpty()?null:rows.getFirst();
    }
    @Transactional(readOnly=true)
    Map<String,Object> config() { return new LinkedHashMap<>(settings.findById(1).orElseThrow().data); }
    @Transactional
    Map<String,Object> config(Map<String,Object> patch) {
        PaymentSettings s=settings.findById(1).orElseThrow();
        var data=new LinkedHashMap<>(s.data);
        Set<String> keys=Set.of("codEnabled","onlinePaymentEnabled","codMinAmount","codMaxAmount","businessName","businessAddress","gstin","homeState","returnWindowDays");
        for (var e:patch.entrySet()) {
            if (!keys.contains(e.getKey())) throw ApiError.bad("property "+e.getKey()+" should not exist");
            Object v=e.getValue();
            if (Set.of("codEnabled","onlinePaymentEnabled").contains(e.getKey()) && !(v instanceof Boolean)) throw ApiError.bad("Invalid "+e.getKey());
            if (Set.of("codMinAmount","codMaxAmount","returnWindowDays").contains(e.getKey()) &&
                (!(v instanceof Number n) || n.doubleValue()<(e.getKey().equals("returnWindowDays") ? 1 : 0))) throw ApiError.bad("Invalid "+e.getKey());
            data.put(e.getKey(),v);
        }
        s.data=data; return new LinkedHashMap<>(data);
    }
    @Transactional
    PaymentTransaction begin(String gateway,String order,String customer,String key,BigDecimal amount,String name,String phone,String email) {
        if (key!=null) {
            lock("payment:"+key);
            var old=payments.findByRequestKey(key);
            if (old.isPresent()) {
                PaymentTransaction p=old.get();
                if (p.amount.compareTo(amount)!=0 || !Objects.equals(p.orderId,order) || !Objects.equals(p.customerId,customer))
                    throw ApiError.conflict("Idempotency key already used");
                return p;
            }
        }
        PaymentTransaction p=new PaymentTransaction(); p.gatewayId=gateway; p.orderId=order; p.customerId=customer;
        p.requestKey=key; p.amount=amount; p.currency="INR"; p.status="processing";
        p.customerName=name; p.customerPhone=phone; p.customerEmail=email; p.rawResponse=new LinkedHashMap<>();
        return payments.saveAndFlush(p);
    }
    @Transactional
    void response(String gateway,Map<String,Object> raw) {
        var p=payments.locked(gateway).orElseThrow(() -> new ApiError(404,"Not Found","Payment not found"));
        if (!"success".equals(p.status)) p.rawResponse=raw;
    }
    @Transactional
    void complete(String gateway,String paymentId,BigDecimal amount,Map<String,Object> raw) {
        var p=payments.locked(gateway).orElseThrow(() -> new ApiError(404,"Not Found","Payment not found"));
        if (p.amount.compareTo(amount)!=0) throw ApiError.conflict("Payment amount does not match");
        if ("success".equals(p.status)) return;
        p.status="success"; p.paymentId=paymentId; p.rawResponse=raw;
        if (p.orderId!=null) outbox.append("payment.completed",p.orderId,p.orderId,gateway,
            Map.of("orderId",p.orderId,"gatewayId",gateway,"paymentId",paymentId,"amount",p.amount));
    }
    @Transactional
    void failed(String gateway,Map<String,Object> raw) {
        var p=payments.locked(gateway).orElseThrow(() -> new ApiError(404,"Not Found","Payment not found"));
        if (!"success".equals(p.status)) { p.status="failed"; p.rawResponse=raw; }
    }
    @Transactional(readOnly=true)
    PaymentTransaction find(String gateway) {
        return payments.findByGatewayId(gateway).orElseThrow(() -> new ApiError(404,"Not Found","Payment not found"));
    }
    @Transactional(readOnly=true)
    Optional<PaymentTransaction> findIfPresent(String gateway) { return payments.findByGatewayId(gateway); }
    @Transactional(readOnly=true)
    PaymentTransaction forOrder(String order) {
        return payments.findFirstByOrderIdOrderByCreatedAtDesc(order).orElseThrow(() -> ApiError.bad("No Cashfree payment was found for this order"));
    }
    @Transactional(readOnly=true)
    List<Map<String,Object>> history(String phone) {
        var rows=phone==null ? payments.findAll() : payments.findByCustomerPhoneOrderByCreatedAtDesc(phone);
        return rows.stream().sorted(Comparator.comparing((PaymentTransaction p)->p.createdAt).reversed()).map(this::view).toList();
    }
    Map<String,Object> view(PaymentTransaction p) {
        var m=new LinkedHashMap<String,Object>();
        m.put("_id",p.id); m.put("orderId",p.gatewayId); m.put("clientTxnId",p.gatewayId);
        m.put("idempotencyKey",p.gatewayId); m.put("amount",p.amount); m.put("currency",p.currency);
        m.put("status",p.status); m.put("paymentMethod","cashfree"); m.put("createdAt",p.createdAt); m.put("updatedAt",p.updatedAt);
        if (p.orderId!=null) m.put("order",p.orderId);
        if (p.customerId!=null) m.put("customer",p.customerId);
        if (p.paymentId!=null) m.put("paymentId",p.paymentId);
        if (p.customerName!=null) m.put("customerName",p.customerName);
        if (p.customerPhone!=null) m.put("customerPhone",p.customerPhone);
        if (p.customerEmail!=null) m.put("customerEmail",p.customerEmail);
        if (p.rawResponse!=null) m.put("rawResponse",p.rawResponse);
        return m;
    }
    @Transactional
    void refundRecord(String id,String gateway,BigDecimal amount,String status,Map<String,Object> raw) {
        db.update("insert into payment_refunds(refund_id,gateway_id,amount,status,raw_response,updated_at) values (?,?,?,?,cast(? as jsonb),now()) on conflict(refund_id) do update set status=excluded.status,raw_response=excluded.raw_response,updated_at=now()",
            id,gateway,amount,status,json.writeValueAsString(raw));
    }
}

package com.aaharya.paymentsservice;

import com.aaharya.security.ApiError;
import java.math.*;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class PaymentService {
    private final PaymentStore store;
    private final CashfreeClient cashfree;
    private final OrderClient orders;
    private final ObjectMapper json;
    private final String token;
    PaymentService(PaymentStore store,CashfreeClient cashfree,OrderClient orders,ObjectMapper json,@Value("${app.service-token}") String token) {
        this.store=store; this.cashfree=cashfree; this.orders=orders; this.json=json; this.token=token;
    }
    Map<String,Object> config() {
        var result=new LinkedHashMap<>(store.config());
        result.put("enabled",cashfree.configured()); result.put("gateway","Cashfree"); result.put("gatewayMode",cashfree.mode);
        result.put("currency","INR"); result.put("callbackConfigured",cashfree.callbackConfigured()); return result;
    }
    private static String phone(String p) {
        String digits=Objects.toString(p,"").replaceAll("\\D","");
        return digits.length()>=10 ? digits.substring(digits.length()-10) : digits.isEmpty() ? "9999999999" : digits;
    }
    private static String email(String e) {
        if (e==null || e.endsWith("@phone.local") || !e.contains("@") || !e.contains(".")) return "customer@vastramira.store";
        return e.substring(0,Math.min(100,e.length()));
    }
    private static BigDecimal amount(Object n) {
        try { return new BigDecimal(n.toString()).setScale(2,RoundingMode.HALF_UP); }
        catch (Exception e) { throw ApiError.bad("Invalid payment amount"); }
    }
    Map<String,Object> create(PaymentRequests.Create dto,Jwt jwt,String key) {
        if (!Boolean.TRUE.equals(config().get("onlinePaymentEnabled"))) throw ApiError.bad("Online payment is currently disabled by store administration.");
        cashfree.require();
        BigDecimal value=amount(dto.amount());
        if (value.signum()<=0) throw ApiError.bad("Payment amount must be greater than zero.");
        String customer=jwt==null ? null : jwt.getSubject();
        if (dto.orderId()!=null && dto.orderId().matches("[a-fA-F0-9]{24}")) {
            var order=orders.context(dto.orderId(),token);
            if (customer==null || !customer.equals(order.get("customerId"))) throw ApiError.forbidden("Access denied");
            if (value.compareTo(amount(order.get("amount")))!=0) throw ApiError.bad("Payment amount does not match order");
            if (!"awaiting_payment".equals(order.get("state"))) throw ApiError.conflict("Order is not awaiting payment");
        }
        String suffix=dto.orderId()==null ? "cart" : dto.orderId().replaceAll("[^a-zA-Z0-9]","");
        suffix=suffix.substring(Math.max(0,suffix.length()-12));
        String gateway="aah_"+suffix+"_"+System.currentTimeMillis()+"_"+Ids.create().substring(0,6);
        String scoped=key==null ? null : Objects.toString(customer,phone(dto.customerPhone()))+":"+key;
        PaymentTransaction p=store.begin(gateway,dto.orderId(),customer,scoped,value,dto.customerName(),phone(dto.customerPhone()),email(dto.customerEmail()));
        Map<String,Object> raw=p.rawResponse;
        if (raw==null || !raw.containsKey("payment_session_id")) {
            if (!gateway.equals(p.gatewayId)) {
                raw=cashfree.order(p.gatewayId);
            } else {
                raw=cashfree.create(p.gatewayId,value,customer==null ? "p"+phone(dto.customerPhone()) : "c"+customer,
                    Objects.toString(dto.customerName(),"Customer"),phone(dto.customerPhone()),email(dto.customerEmail()),
                    Objects.toString(dto.productInfo(),dto.orderId()==null ? "Vastramira Fashion Purchase" : "Vastramira Order #"+dto.orderId()),dto.orderId());
            }
            if (raw==null || raw.get("payment_session_id")==null) throw new ApiError(502,"Bad Gateway","Cashfree failed to create payment order.");
            store.response(p.gatewayId,raw);
        }
        String session=raw.get("payment_session_id").toString();
        return Map.of("success",true,"orderId",p.gatewayId,"clientTxnId",p.gatewayId,"amount",value,"currency","INR",
            "paymentSessionId",session,"paymentUrl",cashfree.url(session),"gatewayMode",cashfree.mode);
    }
    Map<String,Object> verify(PaymentRequests.Verify dto) {
        String id=List.of(Objects.toString(dto.cashfree_order_id(),""),Objects.toString(dto.order_id(),""),
            Objects.toString(dto.client_txn_id(),""),Objects.toString(dto.vyapar_order_id(),"")).stream().filter(s -> !s.isBlank()).findFirst()
            .orElseThrow(() -> ApiError.bad("cashfree_order_id (or order_id) is required for verification."));
        PaymentTransaction p=store.find(id);
        if (dto.orderId()!=null && !Objects.equals(dto.orderId(),p.orderId)) throw ApiError.conflict("Payment does not belong to order");
        Map<String,Object> raw=cashfree.order(id);
        String status=Objects.toString(raw.get("order_status"),"PENDING").toUpperCase(Locale.ROOT);
        if (!status.equals("PAID")) return Map.of("success",false,"status",status.toLowerCase(Locale.ROOT),
            "message","Payment is not successful yet. Current status: "+status,"orderId",id,"clientTxnId",id);
        String payment=Objects.toString(raw.get("cf_order_id"),id);
        BigDecimal paid=amount(raw.get("order_amount"));
        store.complete(id,payment,paid,raw);
        var result=new LinkedHashMap<String,Object>(); result.put("success",true); result.put("status","success");
        result.put("paymentId",payment); result.put("orderId",id); result.put("clientTxnId",id); result.put("amount",paid);
        result.put("order",null); return result;
    }
    @SuppressWarnings("unchecked")
    Map<String,Object> webhook(byte[] bytes,String timestamp,String signature) {
        if (!cashfree.signature(bytes,timestamp,signature)) throw ApiError.bad("Invalid Cashfree webhook signature.");
        Map<String,Object> body=json.readValue(bytes,Map.class);
        Map<String,Object> data=body.get("data") instanceof Map<?,?> m ? (Map<String,Object>)m : Map.of();
        Map<String,Object> order=data.get("order") instanceof Map<?,?> m ? (Map<String,Object>)m : Map.of();
        Map<String,Object> payment=data.get("payment") instanceof Map<?,?> m ? (Map<String,Object>)m : Map.of();
        Map<String,Object> refund=data.get("refund") instanceof Map<?,?> m ? (Map<String,Object>)m : Map.of();
        String id=Objects.toString(order.getOrDefault("order_id",refund.getOrDefault("order_id",data.getOrDefault("order_id",body.get("order_id")))),"");
        if (id.isBlank()) throw ApiError.bad("Webhook payload missing order_id");
        String type=Objects.toString(body.get("type"),"").toUpperCase(Locale.ROOT);
        String status=Objects.toString(payment.getOrDefault("payment_status",order.get("order_status")),"").toUpperCase(Locale.ROOT);
        boolean refundEvent=type.contains("REFUND")||!refund.isEmpty();
        if(refundEvent) {
            String refundStatus=Objects.toString(refund.getOrDefault("refund_status",data.get("refund_status")),"").toUpperCase(Locale.ROOT);
            String refundId=Objects.toString(refund.get("refund_id"),"");
            String cfRefundId=Objects.toString(refund.get("cf_refund_id"),"");
            PaymentTransaction transaction=store.findIfPresent(id).orElse(null);
            if(transaction!=null) {
                if(!refundId.isBlank()) {
                    BigDecimal refundAmount=amount(refund.getOrDefault("refund_amount",BigDecimal.ZERO));
                    store.refundRecord(refundId,id,refundAmount,refundStatus,body);
                }
                if(transaction.orderId!=null) {
                    var update=new LinkedHashMap<String,Object>(); update.put("orderId",transaction.orderId); update.put("cashfreeOrderId",id);
                    update.put("refundId",refundId); update.put("cfRefundId",cfRefundId); update.put("refundStatus",refundStatus);
                    update.put("details",body); update.put("markRefunded",Set.of("SUCCESS","COMPLETED").contains(refundStatus));
                    orders.refundUpdate(update,token);
                }
            }
            return Map.of("received",true,"orderId",id,"status",refundStatus.isEmpty()?type:refundStatus);
        }
        if (type.equals("PAYMENT_SUCCESS_WEBHOOK") || Set.of("SUCCESS","PAID").contains(status)) {
            PaymentTransaction p=store.find(id);
            BigDecimal paid=amount(payment.getOrDefault("payment_amount",order.getOrDefault("order_amount",p.amount)));
            store.complete(id,Objects.toString(payment.getOrDefault("cf_payment_id",payment.getOrDefault("payment_id",id))),paid,body);
        } else if (type.equals("PAYMENT_FAILED_WEBHOOK") || status.equals("FAILED")) store.failed(id,body);
        return Map.of("received",true,"orderId",id,"status",status.isEmpty() ? type : status);
    }
    @Transactional
    Map<String,Object> refund(Map<String,Object> request) {
        String order=Objects.toString(request.get("orderId"),"");
        PaymentTransaction p=store.forOrder(order);
        if (!"success".equals(p.status)) throw ApiError.bad("Order was not paid through Cashfree");
        BigDecimal requested=amount(request.get("amount"));
        if (requested.signum()<=0 || requested.compareTo(p.amount)>0) throw ApiError.bad("Invalid refund amount");
        String id=Objects.toString(request.getOrDefault("refundId",order)).replaceAll("[^a-zA-Z0-9_-]","_");
        id=id.substring(0,Math.min(40,id.length()));
        store.lockRefund(id);
        Map<String,Object> existing=store.existingRefund(id);
        if(existing!=null) {
            if(!p.gatewayId.equals(existing.get("gatewayId"))||requested.compareTo(amount(existing.get("amount")))!=0) throw ApiError.conflict("Refund ID already used with a different payment or amount");
            Map<String,Object> raw=existing.get("raw") instanceof Map<?,?> m ? (Map<String,Object>)m : Map.of();
            var prior=new LinkedHashMap<String,Object>(); prior.put("skipped",false); prior.put("settled",Set.of("SUCCESS","COMPLETED").contains(Objects.toString(existing.get("status"),"")));
            prior.put("refundId",id); prior.put("status",existing.get("status")); prior.put("amount",existing.get("amount")); prior.put("raw",raw); if(raw.get("cf_refund_id")!=null)prior.put("cfRefundId",raw.get("cf_refund_id")); return prior;
        }
        BigDecimal refunded=BigDecimal.ZERO;
        for(Map<String,Object> row:cashfree.refunds(p.gatewayId)) {
            String existingStatus=Objects.toString(row.get("refund_status"),"").toUpperCase(Locale.ROOT);
            if(!Set.of("CANCELLED","FAILED","REJECTED").contains(existingStatus)) refunded=refunded.add(amount(row.getOrDefault("refund_amount",0)));
        }
        BigDecimal remaining=p.amount.subtract(refunded).max(BigDecimal.ZERO).setScale(2,RoundingMode.HALF_UP);
        if(remaining.signum()==0) return Map.of("skipped",false,"settled",true,"refundId",id,"status","SUCCESS","amount",BigDecimal.ZERO);
        BigDecimal actual=requested.min(remaining);
        Map<String,Object> raw=cashfree.refund(p.gatewayId,id,actual,Objects.toString(request.get("note"),"Order refund"));
        String status=Objects.toString(raw.get("refund_status"),"PENDING").toUpperCase(Locale.ROOT);
        store.refundRecord(id,p.gatewayId,actual,status,raw);
        var result=new LinkedHashMap<String,Object>(); result.put("skipped",false); result.put("settled",Set.of("SUCCESS","COMPLETED").contains(status));
        result.put("refundId",id); result.put("status",status); result.put("amount",actual); result.put("raw",raw);
        if (raw.get("cf_refund_id")!=null) result.put("cfRefundId",raw.get("cf_refund_id"));
        return result;
    }
}

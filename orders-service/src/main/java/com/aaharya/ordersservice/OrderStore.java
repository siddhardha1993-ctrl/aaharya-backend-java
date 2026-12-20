package com.aaharya.ordersservice;

import com.aaharya.messaging.Outbox;
import com.aaharya.security.ApiError;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class OrderStore {
    private final OrderRepository orders;
    private final JdbcTemplate db;
    private final Outbox outbox;
    private final ObjectMapper json;
    OrderStore(OrderRepository orders,JdbcTemplate db,Outbox outbox,ObjectMapper json) { this.orders=orders; this.db=db; this.outbox=outbox; this.json=json; }
    private void lock(String key) { db.query("select pg_advisory_xact_lock(hashtext(?))",rs -> {},key); }
    @Transactional
    Order create(String customer,String seller,String key,String hash,BigDecimal total,Map<String,Object> data,String status) {
        if (key!=null) {
            lock("order:"+customer+":"+key);
            var previous=orders.findByCustomerIdAndRequestKey(customer,key);
            if (previous.isPresent()) {
                if (!Objects.equals(previous.get().requestHash,hash)) throw ApiError.conflict("Idempotency key already used");
                return previous.get();
            }
        }
        Order o=new Order(); o.customerId=customer; o.sellerId=seller; o.requestKey=key; o.requestHash=hash;
        o.totalAmount=total; o.data=data; o.status=status; o.sagaState="new"; orders.saveAndFlush(o);
        history(o.id,null,status,customer);
        return o;
    }
    @Transactional(readOnly=true)
    Order get(String id) {
        return orders.findById(id).orElseThrow(() -> new ApiError(404,"Not Found","Order with ID "+id+" not found"));
    }
    @Transactional(readOnly=true)
    List<Order> list(String customer,String seller) {
        if (customer!=null) return orders.findByCustomerIdOrderByCreatedAtDesc(customer);
        if (seller!=null) return orders.findBySellerIdOrderByCreatedAtDesc(seller);
        return orders.findAll().stream().sorted(Comparator.comparing((Order o)->o.createdAt).reversed()).toList();
    }
    @SuppressWarnings("unchecked")
    @Transactional(readOnly=true)
    List<Map<String,Object>> analytics(Instant from,Instant to,String seller) {
        String sql="select id,customer_id,seller_id,status,total_amount,data::text as data_json,created_at from orders where created_at>=? and created_at<=?"+
            (seller==null?"":" and seller_id=?")+" order by created_at";
        var rows=seller==null?db.queryForList(sql,from,to):db.queryForList(sql,from,to,seller);
        return rows.stream().map(row -> {
            Map<String,Object> result=new LinkedHashMap<>((Map<String,Object>)json.readValue(row.get("data_json").toString(),Map.class));
            result.put("_id",row.get("id")); result.put("customer",row.get("customer_id")); result.put("seller",row.get("seller_id"));
            result.put("status",row.get("status")); result.put("totalAmount",row.get("total_amount")); result.put("createdAt",row.get("created_at"));
            return result;
        }).toList();
    }
    @Transactional(readOnly=true)
    List<String> customerIdsBefore(Instant before) {
        return db.queryForList("select distinct customer_id from orders where created_at<?",String.class,before);
    }
    @Transactional(readOnly=true)
    List<Order> pending() { return orders.findBySagaStateIn(List.of("new","book_pending","paid_pending","cancel_pending")); }
    private void history(String id,String from,String to,String actor) {
        db.update("insert into order_status_history(id,order_id,from_status,to_status,actor_id,created_at) values (?,?,?,?,?,now())",
            Ids.create(),id,from,to,actor);
    }
    @Transactional
    boolean advance(String id,String expected,String state,String status,Map<String,Object> patch,String actor,String event) {
        Order o=orders.locked(id).orElseThrow(() -> new ApiError(404,"Not Found","Order not found"));
        if (!o.sagaState.equals(expected)) return false;
        String before=o.status; o.sagaState=state;
        if (status!=null) o.status=status;
        if (patch!=null) o.data.putAll(patch);
        if (!before.equals(o.status)) history(id,before,o.status,actor);
        if (event!=null) {
            var payload=new LinkedHashMap<String,Object>();
            payload.put("orderId",id); payload.put("customerId",o.customerId); payload.put("status",o.status);
            if ("order.created".equals(event)) {
                payload.put("sellerId",o.sellerId);
                var customer=new LinkedHashMap<String,Object>();
                if (o.data.get("customerName")!=null) customer.put("name",o.data.get("customerName"));
                if (o.data.get("customerPhone")!=null) customer.put("phone",o.data.get("customerPhone"));
                var summary=new LinkedHashMap<String,Object>();
                summary.put("_id",o.id); summary.put("id",o.id); summary.put("orderId",o.id);
                summary.put("totalAmount",o.totalAmount); summary.put("items",o.data.getOrDefault("items",List.of()));
                summary.put("seller",o.sellerId); summary.put("status",o.status); summary.put("createdAt",o.createdAt);
                summary.put("customer",customer); summary.put("customerName",o.data.get("customerName"));
                summary.put("customerPhone",o.data.get("customerPhone"));
                summary.put("paymentMethod",o.data.get("paymentMethod")); summary.put("isPaid",o.data.get("isPaid"));
                payload.put("newOrder",summary);
            }
            outbox.append(event,id,id,null,payload);
        }
        return true;
    }
    @Transactional
    boolean cashfreeRefundUpdate(String id,String refundId,String cfRefundId,String refundStatus,Map<String,Object> details,boolean markRefunded) {
        Order o=orders.locked(id).orElse(null); if(o==null) return false;
        var patch=new LinkedHashMap<String,Object>();
        if(refundId!=null&&!refundId.isBlank())patch.put("cashfreeRefundId",refundId);
        if(refundStatus!=null&&!refundStatus.isBlank())patch.put("cashfreeRefundStatus",refundStatus);
        var paymentDetails=new LinkedHashMap<String,Object>(); if(o.data.get("paymentDetails") instanceof Map<?,?> existing) existing.forEach((k,v)->paymentDetails.put(Objects.toString(k),v));
        if(details!=null)paymentDetails.put("cashfreeRefund",details); if(cfRefundId!=null&&!cfRefundId.isBlank())paymentDetails.put("cfRefundId",cfRefundId);
        if(details!=null||cfRefundId!=null)patch.put("paymentDetails",paymentDetails);
        String next=markRefunded&&"refund_initiated".equals(o.status)?"refunded":null;
        if(next!=null)patch.put("refundedAt",Instant.now().toString());
        return advance(id,o.sagaState,o.sagaState,next,patch,"cashfree",next==null?null:"order.status.updated");
    }
    @Transactional
    void payment(String id,String gatewayId,String paymentId,BigDecimal amount,String eventId) {
        lock("payment-event:"+eventId);
        Integer count=db.queryForObject("select count(*) from inbox_events where event_id=?",Integer.class,eventId);
        if (count!=null && count>0) return;
        Order o=orders.locked(id).orElseThrow(() -> new ApiError(404,"Not Found","Order not found"));
        if (o.totalAmount.compareTo(amount)!=0) throw ApiError.conflict("Payment amount does not match order");
        if ("awaiting_payment".equals(o.sagaState)) {
            o.sagaState="paid_pending"; o.data.put("paymentId",paymentId); o.data.put("cashfreeOrderId",gatewayId);
            o.data.put("clientTxnId",gatewayId); o.data.put("isPaid",true); o.data.put("paymentDate",Instant.now().toString());
        } else if (!Set.of("paid_pending","done").contains(o.sagaState)) {
            throw ApiError.conflict("Payment received for an order requiring reconciliation");
        }
        db.update("insert into inbox_events(event_id) values (?)",eventId);
    }
    @Transactional(readOnly=true)
    List<Map<String,Object>> history(String id) {
        return db.queryForList("select id as \"_id\", from_status as \"fromStatus\", to_status as \"toStatus\", actor_id as \"actorId\", created_at as \"createdAt\" from order_status_history where order_id=? order by created_at",id);
    }
    static Map<String,Object> view(Order o) {
        var m=new LinkedHashMap<>(o.data);
        m.put("_id",o.id); m.put("customer",o.customerId);
        if (o.sellerId!=null) m.put("seller",o.sellerId);
        m.put("status",o.status); m.put("totalAmount",o.totalAmount); m.put("createdAt",o.createdAt); m.put("updatedAt",o.updatedAt);
        return m;
    }
}

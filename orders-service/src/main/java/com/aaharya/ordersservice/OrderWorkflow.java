package com.aaharya.ordersservice;

import com.aaharya.security.ApiError;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class OrderWorkflow {
    private final OrderStore store;
    private final CatalogClient catalog;
    private final ShoppingClient shopping;
    private final String token;
    OrderWorkflow(OrderStore store,CatalogClient catalog,ShoppingClient shopping,@Value("${app.service-token}") String token) {
        this.store=store; this.catalog=catalog; this.shopping=shopping; this.token=token;
    }
    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> items(Order o) {
        var result=new ArrayList<Map<String,Object>>();
        for (var item:(List<Map<String,Object>>)o.data.get("items")) {
            var row=new LinkedHashMap<String,Object>(); row.put("product",item.get("product")); row.put("quantity",item.get("quantity"));
            for (String k:List.of("size","color")) if (item.get(k)!=null) row.put(k,item.get(k));
            result.add(row);
        }
        return result;
    }
    private void redeem(Order o,boolean reverse) {
        Object code=o.data.get("couponCode");
        if (code!=null) shopping.redeem(o.id,new ShoppingClient.Redemption(code.toString(),
            new BigDecimal(o.data.get("subtotal").toString()),reverse),token);
    }
    void run(String id) {
        for (int i=0;i<5;i++) {
            Order o=store.get(id);
            switch(o.sagaState) {
                case "new" -> {
                    var reservation=catalog.reserve(id,items(o),token);
                    if (!"reserved".equals(reservation.get("state")) && !"committed".equals(reservation.get("state")))
                        throw ApiError.conflict("Reservation is no longer available");
                    boolean online=!"cod".equals(o.data.get("paymentMethod"));
                    store.advance(id,"new",online ? "awaiting_payment" : "book_pending",null,null,null,null);
                }
                case "book_pending", "paid_pending" -> {
                    catalog.transition(id,"committed",token); redeem(o,false);
                    boolean paid="paid_pending".equals(o.sagaState);
                    store.advance(id,o.sagaState,"done",paid ? "placed" : null,Map.of("stockDeducted",true),null,"order.created");
                }
                case "cancel_pending" -> {
                    catalog.transition(id,"released",token); redeem(o,true);
                    store.advance(id,"cancel_pending","cancelled","cancelled",Map.of("stockDeducted",false,
                        "cancelledAt",Instant.now().toString()),null,"order.cancelled");
                }
                default -> { return; }
            }
        }
    }
    @Scheduled(fixedDelayString="${app.saga-recovery-ms:10000}")
    void recover() {
        for (Order o:store.pending()) {
            try { run(o.id); } catch (RuntimeException ignored) {
                // The durable state is retained for the next recovery pass.
            }
        }
    }
}

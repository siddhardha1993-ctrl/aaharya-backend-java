package com.aaharya.ordersservice;

import com.aaharya.security.ApiError;
import java.math.*;
import java.time.*;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class OrderService {
    private final OrderStore store;
    private final OrderWorkflow workflow;
    private final CatalogClient catalog;
    private final ShoppingClient shopping;
    private final PaymentClient payments;
    private final ObjectMapper json;
    private final String token,homeState;
    OrderService(OrderStore store,OrderWorkflow workflow,CatalogClient catalog,ShoppingClient shopping,PaymentClient payments,
        ObjectMapper json,@Value("${app.service-token}") String token,@Value("${app.billing-home-state}") String homeState) {
        this.store=store; this.workflow=workflow; this.catalog=catalog; this.shopping=shopping; this.payments=payments;
        this.json=json; this.token=token; this.homeState=homeState;
    }
    private static BigDecimal money(Object n) { return n==null ? BigDecimal.ZERO : new BigDecimal(n.toString()).setScale(2,RoundingMode.HALF_UP); }
    private String hash(Object value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(value))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static Map<String,Object> fields(Object... pairs) {
        var m=new LinkedHashMap<String,Object>();
        for (int i=0;i<pairs.length;i+=2) if (pairs[i+1]!=null) m.put((String)pairs[i],pairs[i+1]);
        return m;
    }
    private String ref(Object v) { return v instanceof Map<?,?> m ? Objects.toString(m.get("_id"),null) : Objects.toString(v,null); }
    private String role(Jwt jwt) { return Objects.toString(jwt.getClaimAsString("role"),""); }
    private boolean admin(Jwt jwt) { return Set.of("admin","superadmin").contains(role(jwt)); }
    private void access(Order o,Jwt jwt) {
        if (admin(jwt) || ("customer".equals(role(jwt)) && o.customerId.equals(jwt.getSubject())) ||
            ("seller".equals(role(jwt)) && Objects.equals(o.sellerId,jwt.getSubject()))) return;
        throw ApiError.forbidden("Access denied");
    }
    Map<String,Object> create(OrderRequests.Create dto,Jwt jwt,String key) {
        if (key!=null && (key.isBlank() || key.length()>200)) throw ApiError.bad("Invalid idempotency key");
        var lines=new ArrayList<Map<String,Object>>();
        BigDecimal subtotal=BigDecimal.ZERO;
        String seller=null;
        for (var item:dto.items()) {
            if (!item.product().matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid product ID: "+item.product());
            Map<String,Object> p;
            try { p=catalog.product(item.product(),token); }
            catch (feign.FeignException.NotFound e) { throw new ApiError(404,"Not Found","Product with ID "+item.product()+" not found"); }
            String current=ref(p.get("seller"));
            if (seller!=null && current!=null && !seller.equals(current))
                throw ApiError.bad("Products from multiple sellers cannot be combined in a single order");
            if (current!=null) seller=current;
            BigDecimal price=money(p.get("salePrice"));
            if (price.signum()<=0) price=money(p.get("price"));
            BigDecimal total=price.multiply(BigDecimal.valueOf(item.quantity())).setScale(2,RoundingMode.HALF_UP);
            Object image=p.get("images") instanceof List<?> images && !images.isEmpty() ? images.getFirst() : null;
            lines.add(fields("_id",Ids.create(),"product",item.product(),"name",p.get("name"),"image",image,
                "size",item.size(),"color",item.color(),"quantity",item.quantity(),"price",price,"discount",p.getOrDefault("discount",0),"total",total));
            subtotal=subtotal.add(total);
        }
        BigDecimal discount=BigDecimal.ZERO;
        String coupon=null;
        if (dto.couponCode()!=null && !dto.couponCode().isBlank()) {
            var result=shopping.validate(new ShoppingClient.Redemption(dto.couponCode(),subtotal,false),token);
            discount=money(result.get("discountAmount")); coupon=ref(result.get("code"));
        }
        BigDecimal total=subtotal.subtract(discount).setScale(2,RoundingMode.HALF_UP);
        String method=Objects.toString(dto.paymentMethod(),"cod").trim().toLowerCase(Locale.ROOT);
        boolean online=Set.of("online","upi","card","cashfree").contains(method);
        if (!online && !"cod".equals(method)) throw ApiError.bad("Unsupported payment method.");
        var config=payments.config(token);
        if (online && !Boolean.TRUE.equals(config.get("onlinePaymentEnabled"))) throw ApiError.bad("Online payment is currently disabled by store administration.");
        if (!online) {
            if (!Boolean.TRUE.equals(config.get("codEnabled"))) throw ApiError.bad("Cash on Delivery is currently disabled by store administration.");
            BigDecimal min=money(config.get("codMinAmount")), max=money(config.get("codMaxAmount"));
            if (min.signum()>0 && total.compareTo(min)<0) throw ApiError.bad("Cash on Delivery is only available for orders above ₹"+min.stripTrailingZeros().toPlainString()+".");
            if (max.signum()>0 && total.compareTo(max)>0) throw ApiError.bad("Cash on Delivery is not available for orders above ₹"+max.stripTrailingZeros().toPlainString()+". Please pay online.");
        }
        String state=Objects.toString(dto.customerState(),homeState);
        Object billing=dto.billingAddress()!=null ? dto.billingAddress() : fields("name",dto.customerName(),"phone",dto.customerPhone(),"line1",dto.deliveryAddress(),"state",state);
        Object shipping=dto.shippingAddress()!=null ? dto.shippingAddress() : billing;
        var data=fields("items",lines,"subtotal",subtotal,"discountAmount",discount,"couponCode",coupon,
            "deliveryFee",0,"tax",0,"cgst",0,"sgst",0,"igst",0,"deliveryAddress",dto.deliveryAddress(),
            "billingAddressObj",billing,"shippingAddressObj",shipping,"deliveryMethod",Objects.toString(dto.deliveryMethod(),"standard"),
            "customerName",dto.customerName(),"customerPhone",dto.customerPhone(),"paymentMethod",method,
            "isPaid",false,"stockDeducted",false);
        Order order=store.create(jwt.getSubject(),seller,key,hash(dto),total,data,online ? "pending_payment" : "placed");
        workflow.run(order.id);
        return OrderStore.view(store.get(order.id));
    }
    Map<String,Object> one(String id,Jwt jwt) { Order o=store.get(id); access(o,jwt); return OrderStore.view(o); }
    List<Map<String,Object>> list(String customer,String seller,Jwt jwt) {
        if (customer==null && seller==null && !admin(jwt)) throw ApiError.forbidden("Access denied");
        if (customer!=null && !admin(jwt) && !("customer".equals(role(jwt)) && customer.equals(jwt.getSubject())))
            throw ApiError.forbidden("You can only view your own orders");
        if (seller!=null && !admin(jwt) && !("seller".equals(role(jwt)) && seller.equals(jwt.getSubject())))
            throw ApiError.forbidden("You can only view your own seller orders");
        return store.list(customer,seller).stream().map(OrderStore::view).toList();
    }
    Map<String,Object> search(String seller,Map<String,String> f,Jwt jwt) {
        var rows=new ArrayList<>(list(null,seller,jwt));
        var base=new ArrayList<>(rows);
        String payment=f.get("payment");
        if ("paid".equals(payment)) { rows.removeIf(r -> !Boolean.TRUE.equals(r.get("isPaid"))); base.removeIf(r -> !Boolean.TRUE.equals(r.get("isPaid"))); }
        if ("unpaid".equals(payment)) { rows.removeIf(r -> Boolean.TRUE.equals(r.get("isPaid"))); base.removeIf(r -> Boolean.TRUE.equals(r.get("isPaid"))); }
        Instant from=dateBound(f.get("from"),false), to=dateBound(f.get("to"),true);
        if (from!=null || to!=null) {
            rows.removeIf(r -> !within(r.get("createdAt"),from,to));
            base.removeIf(r -> !within(r.get("createdAt"),from,to));
        }
        String search=Objects.toString(f.get("q"),Objects.toString(f.get("customer"),"")).trim();
        if (!search.isBlank()) {
            String clean=search.startsWith("#")?search.substring(1).trim():search;
            String needle=clean.toLowerCase(Locale.ROOT);
            java.util.function.Predicate<Map<String,Object>> matches=r ->
                contains(r.get("customerName"),needle) || contains(r.get("customerPhone"),needle) ||
                contains(r.get("deliveryAddress"),needle) || Objects.toString(r.get("_id"),"").toLowerCase(Locale.ROOT).contains(needle);
            rows.removeIf(matches.negate()); base.removeIf(matches.negate());
        }
        String status=f.get("status");
        if (status==null || status.isBlank() || "all".equals(status)) {
            rows.removeIf(r -> "pending_payment".equals(r.get("status")));
            base.removeIf(r -> "pending_payment".equals(r.get("status")));
        } else if ("active".equals(status)) {
            Set<String> active=Set.of("placed","confirmed","packed","shipped","out_for_delivery","return_requested","returned","refund_initiated","refunded");
            rows.removeIf(r -> !active.contains(r.get("status")));
        } else if ("new".equals(status)) rows.removeIf(r -> !"placed".equals(r.get("status")));
        else rows.removeIf(r -> !status.equals(r.get("status")));

        String requestedSort=f.getOrDefault("sortBy","createdAt");
        final String sortBy=Set.of("createdAt","updatedAt","totalAmount","status","customerName").contains(requestedSort)?requestedSort:"createdAt";
        Comparator<Map<String,Object>> comparator=(a,b) -> compareSort(sortValue(a.get(sortBy)),sortValue(b.get(sortBy)));
        if (!"asc".equals(f.get("sortOrder"))) comparator=comparator.reversed();
        rows.sort(comparator);
        int page=positive(f.get("page"),1), limit=Math.min(100,positive(f.get("limit"),10));
        int total=rows.size(), start=(int)Math.min(total,(long)(page-1)*limit);
        var counts=new LinkedHashMap<String,Integer>();
        for (var row:base) counts.merge(Objects.toString(row.get("status"),""),1,Integer::sum);
        return fields("data",rows.subList(start,Math.min(total,start+limit)),"total",total,"page",page,"limit",limit,
            "totalPages",Math.max(1,(total+limit-1)/limit),"statusCounts",counts);
    }
    private boolean contains(Object value,String needle) { return Objects.toString(value,"").toLowerCase(Locale.ROOT).contains(needle); }
    private Object sortValue(Object value) {
        if (value instanceof Number n) return new BigDecimal(n.toString());
        if (value instanceof Instant) return value;
        return value==null?null:value.toString().toLowerCase(Locale.ROOT);
    }
    private int compareSort(Object a,Object b) {
        if (a==b) return 0;
        if (a==null) return -1;
        if (b==null) return 1;
        if (a instanceof BigDecimal x && b instanceof BigDecimal y) return x.compareTo(y);
        if (a instanceof Instant x && b instanceof Instant y) return x.compareTo(y);
        return a.toString().compareTo(b.toString());
    }
    private Instant dateBound(String value,boolean end) {
        if (value==null || value.isBlank()) return null;
        try {
            try { return Instant.parse(value); }
            catch (java.time.format.DateTimeParseException ignored) {
                var date=LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant();
                return end?date.plusSeconds(86_400).minusMillis(1):date;
            }
        } catch (RuntimeException e) { throw ApiError.bad("Invalid date range"); }
    }
    private boolean within(Object raw,Instant from,Instant to) {
        Instant created=raw instanceof Instant i?i:Instant.parse(raw.toString());
        return (from==null || !created.isBefore(from)) && (to==null || !created.isAfter(to));
    }
    private int positive(String value,int fallback) {
        try { return Math.max(1,Integer.parseInt(value)); } catch (Exception e) { return fallback; }
    }
    private static final List<String> STEPS=List.of("placed","confirmed","packed","shipped","out_for_delivery","delivered");
    private void transition(String from,String to) {
        if (from.equals(to)) return;
        int a=STEPS.indexOf(from), b=STEPS.indexOf(to);
        if (a>=0 && b>=0) {
            if (b!=a+1) throw ApiError.bad("Cannot "+(b<a ? "move order backwards" : "skip status")+" from "+from+" to "+to);
            return;
        }
        if ("cancelled".equals(to) && Set.of("pending_payment","placed","confirmed","packed","shipped").contains(from)) return;
        if ("delivered".equals(from) && Set.of("return_requested","returned","refund_initiated","refunded").contains(to)) return;
        if ("return_requested".equals(from) && Set.of("returned","refund_initiated","refunded").contains(to)) return;
        if ("returned".equals(from) && Set.of("refund_initiated","refunded").contains(to)) return;
        if ("refund_initiated".equals(from) && "refunded".equals(to)) return;
        throw ApiError.bad("Invalid status transition from "+from+" to "+to);
    }
    Map<String,Object> status(String id,OrderRequests.Status dto,Jwt jwt) {
        Order o=store.get(id); access(o,jwt);
        if (!admin(jwt) && !"seller".equals(role(jwt))) throw ApiError.forbidden("Access denied");
        String next=switch(dto.status().trim().toLowerCase(Locale.ROOT)) {
            case "accepted","accept" -> "confirmed"; case "new" -> "placed"; case "completed" -> "delivered";
            default -> dto.status().trim().toLowerCase(Locale.ROOT);
        };
        transition(o.status,next);
        if ("cancelled".equals(next)) return cancel(id,jwt,false);
        if ("refund_initiated".equals(next) && Boolean.TRUE.equals(o.data.get("isPaid"))) {
            var result=payments.refund(Map.of("orderId",id,"amount",o.totalAmount,"refundId",id,"note","Admin initiated refund"),token);
            if (Boolean.TRUE.equals(result.get("settled"))) next="refunded";
        }
        var patch=fields();
        if ("shipped".equals(next)) {
            patch.put("shippedAt",Instant.now().toString());
            if (dto.trackingNumber()!=null) patch.put("trackingNumber",dto.trackingNumber());
            if (dto.courierName()!=null) patch.put("courierName",dto.courierName());
        }
        if ("delivered".equals(next)) patch.put("deliveredAt",Instant.now().toString());
        if ("refunded".equals(next)) patch.put("refundedAt",Instant.now().toString());
        store.advance(id,o.sagaState,o.sagaState,next,patch,jwt.getSubject(),"order.status.updated");
        return OrderStore.view(store.get(id));
    }
    Map<String,Object> cancel(String id,Jwt jwt,boolean customerOnly) {
        Order o=store.get(id); access(o,jwt);
        if (customerOnly && !o.customerId.equals(jwt.getSubject())) throw ApiError.bad("You can only cancel your own orders");
        if (Set.of("shipped","out_for_delivery").contains(o.status)) throw ApiError.bad("Order already shipped. Please request a return once delivered.");
        if ("delivered".equals(o.status)) throw ApiError.bad("Cannot cancel a delivered order");
        transition(o.status,"cancelled");
        if (!"cancelled".equals(o.status)) {
            store.advance(id,o.sagaState,"cancel_pending",null,null,jwt.getSubject(),null);
            workflow.run(id);
        }
        return OrderStore.view(store.get(id));
    }
    Map<String,Object> refund(String id,Jwt jwt) {
        Order o=store.get(id); access(o,jwt);
        if (!admin(jwt) && !"seller".equals(role(jwt))) throw ApiError.forbidden("Access denied");
        if (!"cancelled".equals(o.status) || !Boolean.TRUE.equals(o.data.get("isPaid"))) throw ApiError.bad("Only paid canceled orders can be refunded");
        String method=Objects.toString(o.data.get("paymentMethod"),"").toLowerCase(Locale.ROOT);
        if (!Set.of("online","upi","card","cashfree").contains(method))
            throw ApiError.bad("Only paid online orders can be refunded through this action");
        var result=payments.refund(Map.of("orderId",id,"amount",o.totalAmount,"refundId",id,"note","Cancellation refund"),token);
        store.advance(id,o.sagaState,o.sagaState,Boolean.TRUE.equals(result.get("settled")) ? "refunded" : "refund_initiated",
            result,jwt.getSubject(),"order.status.updated");
        return OrderStore.view(store.get(id));
    }
    Map<String,Object> requestReturn(String id,String reason,Jwt jwt) {
        Order o=store.get(id);
        if (!o.customerId.equals(jwt.getSubject())) throw ApiError.forbidden("Access denied");
        if (!"delivered".equals(o.status) || reason==null || reason.isBlank()) throw ApiError.bad("A delivered order and return reason are required");
        store.advance(id,o.sagaState,o.sagaState,"return_requested",Map.of("returnReason",reason),jwt.getSubject(),"order.return.requested");
        return OrderStore.view(store.get(id));
    }
}

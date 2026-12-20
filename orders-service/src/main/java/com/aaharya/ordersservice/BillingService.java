package com.aaharya.ordersservice;

import com.aaharya.security.ApiError;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
class BillingService {
    private final JdbcTemplate db;
    private final OrderStore orders;
    private final ObjectMapper json;
    private final PaymentClient payments;
    private final CatalogClient catalog;
    private final IdentityClient identity;
    private final String serviceToken;
    BillingService(JdbcTemplate db, OrderStore orders, ObjectMapper json, PaymentClient payments, CatalogClient catalog, IdentityClient identity,
                   @Value("${app.service-token}") String serviceToken) {
        this.db=db; this.orders=orders; this.json=json; this.payments=payments; this.catalog=catalog; this.identity=identity; this.serviceToken=serviceToken;
    }

    private static BigDecimal money(Object v) { try { return new BigDecimal(Objects.toString(v,"0")).setScale(2,RoundingMode.HALF_UP); } catch(Exception e) { return BigDecimal.ZERO.setScale(2); } }
    private String serialize(Object v) { try { return json.writeValueAsString(v); } catch(Exception e) { throw new IllegalStateException(e); } }
    @SuppressWarnings("unchecked") private Map<String,Object> parse(Object v) {
        if (v instanceof Map<?,?> m) return (Map<String,Object>)m;
        try { return json.readValue(Objects.toString(v,"{}"),new TypeReference<>(){}); } catch(Exception e) { return new LinkedHashMap<>(); }
    }
    private String actorRole(Jwt jwt) { return Objects.toString(jwt.getClaimAsString("role"),""); }
    private boolean staff(Jwt jwt) { return Set.of("admin","superadmin","seller").contains(actorRole(jwt)); }
    private boolean admin(Jwt jwt) { return Set.of("admin","superadmin").contains(actorRole(jwt)); }
    private void access(Order o, Jwt jwt) {
        String role=actorRole(jwt);
        if (("customer".equals(role)&&o.customerId.equals(jwt.getSubject())) || ("seller".equals(role)&&Objects.equals(o.sellerId,jwt.getSubject())) || admin(jwt)) return;
        throw ApiError.forbidden("Access denied");
    }
    private void staffAccess(Jwt jwt) { if(!staff(jwt)) throw ApiError.forbidden("Staff access required"); }
    private String nextNumber(String prefix) {
        String day=LocalDate.now(ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE), key=prefix+"-"+day;
        db.update("insert into sequence_counters(name,value) values (?,1) on conflict(name) do update set value=sequence_counters.value+1",key);
        Long seq=db.queryForObject("select value from sequence_counters where name=?",Long.class,key);
        return prefix+"-"+day+"-"+String.format("%04d",seq==null?1:seq);
    }
    private Map<String,Object> record(String table,String id) {
        var rows=db.query("select id,order_id,data,created_at,updated_at from "+table+" where id=?",(rs,n)->{
            var m=parse(rs.getObject("data")); m.put("_id",rs.getString("id")); m.put("id",rs.getString("id")); m.put("order",rs.getString("order_id"));
            m.put("createdAt",rs.getTimestamp("created_at").toInstant()); if(rs.getTimestamp("updated_at")!=null)m.put("updatedAt",rs.getTimestamp("updated_at").toInstant()); return m;
        },id);
        if(rows.isEmpty()) throw new ApiError(404,"Not Found",table.equals("invoices")?"Invoice not found":table.equals("credit_notes")?"Credit note not found":"Return request not found");
        return rows.getFirst();
    }
    private Map<String,Object> invoice(String id, Jwt jwt) {
        Order o=orders.get(id); access(o,jwt);
        var existing=db.query("select id from invoices where order_id=?",(r,n)->r.getString(1),id);
        if(!existing.isEmpty()) return record("invoices",existing.getFirst());
        if(!Set.of("confirmed","packed","shipped","out_for_delivery","delivered","return_requested","returned","refund_initiated","refunded").contains(o.status)) throw ApiError.bad("Invoice is issued after the order is confirmed");
        Map<String,Object> data=new LinkedHashMap<>();
        data.put("invoiceNumber",nextNumber("INV")); data.put("invoiceDate",Instant.now()); data.put("order",id); data.put("customer",o.customerId);
        data.put("seller",o.sellerId); data.put("customerName",o.data.get("customerName")); data.put("customerPhone",o.data.get("customerPhone"));
        data.put("billingAddress",o.data.get("deliveryAddress")); data.put("shippingAddress",o.data.get("deliveryAddress"));
        Object billingAddressObj=o.data.get("billingAddressObj");
        if(billingAddressObj==null) {
            var fallback=new LinkedHashMap<String,Object>();
            fallback.put("name",o.data.get("customerName")); fallback.put("phone",o.data.get("customerPhone"));
            fallback.put("line1",o.data.get("deliveryAddress")); billingAddressObj=fallback;
        }
        Object shippingAddressObj=o.data.get("shippingAddressObj");
        data.put("billingAddressObj",billingAddressObj);
        data.put("shippingAddressObj",shippingAddressObj==null?billingAddressObj:shippingAddressObj);
        Map<String,Object> business=businessProfile(o.sellerId);
        data.put("businessName",business.get("businessName")); data.put("businessAddress",business.get("businessAddress"));
        if(business.get("gstin")!=null)data.put("gstin",business.get("gstin")); if(business.get("sellerAddress")!=null)data.put("sellerAddress",business.get("sellerAddress"));
        data.put("items",invoiceLines(o)); data.put("subtotal",o.data.getOrDefault("subtotal",0)); data.put("discountAmount",o.data.getOrDefault("discountAmount",0));
        data.put("couponCode",o.data.get("couponCode")); data.put("tax",o.data.getOrDefault("tax",0)); data.put("cgst",o.data.getOrDefault("cgst",0));
        data.put("sgst",o.data.getOrDefault("sgst",0)); data.put("igst",o.data.getOrDefault("igst",0)); data.put("deliveryFee",o.data.getOrDefault("deliveryFee",0));
        data.put("grandTotal",o.totalAmount); data.put("paymentMethod",o.data.get("paymentMethod")); data.put("paymentId",o.data.get("paymentId")); data.put("isPaid",o.data.get("isPaid"));
        String doc=serialize(data), docId=Ids.create();
        db.update("insert into invoices(id,order_id,number,data,created_at) values (?,?,?,?::jsonb,now()) on conflict(order_id) do nothing",docId,id,data.get("invoiceNumber"),doc);
        String winner=db.queryForObject("select id from invoices where order_id=?",String.class,id);
        return record("invoices",winner);
    }
    private Map<String,Object> businessProfile(String sellerId) {
        Map<String,Object> settings=payments.config(serviceToken);
        var profile=new LinkedHashMap<String,Object>(); profile.put("businessName",Objects.toString(settings.get("businessName"),"Vastramira"));
        profile.put("businessAddress",Objects.toString(settings.get("businessAddress"),"India")); profile.put("gstin",settings.get("gstin")); profile.put("sellerAddress",null);
        if(sellerId!=null&&!sellerId.isBlank()) {
            Map<String,Object> seller=identity.seller(sellerId,serviceToken);
            if("seller".equals(seller.get("role"))||seller.get("storeName")!=null) {
                profile.put("businessName",Objects.toString(seller.get("storeName"),Objects.toString(seller.get("name"),Objects.toString(profile.get("businessName")))));
                profile.put("businessAddress",Objects.toString(seller.get("address"),Objects.toString(profile.get("businessAddress"))));
                profile.put("sellerAddress",Objects.toString(seller.get("address"),Objects.toString(profile.get("businessAddress"))));
                if(seller.get("gstin")!=null) profile.put("gstin",seller.get("gstin"));
            }
        }
        return profile;
    }
    private List<Map<String,Object>> invoiceLines(Order order) {
        Object raw=order.data.get("items"); if(!(raw instanceof List<?> items)) return List.of();
        BigDecimal subtotal=money(order.data.get("subtotal")),discount=money(order.data.get("discountAmount")),tax=money(order.data.get("tax"));
        BigDecimal netGoods=subtotal.subtract(discount).max(BigDecimal.ZERO); var result=new ArrayList<Map<String,Object>>();
        for(Object value:items) if(value instanceof Map<?,?> item) {
            BigDecimal price=money(item.get("price")); int quantity=Integer.parseInt(Objects.toString(item.get("quantity"),"0"));
            BigDecimal lineAmount=price.multiply(BigDecimal.valueOf(quantity)).setScale(2,RoundingMode.HALF_UP);
            BigDecimal itemTotal=money(item.get("total"));
            BigDecimal discountShare=subtotal.signum()>0?discount.multiply(itemTotal).divide(subtotal,2,RoundingMode.HALF_UP):BigDecimal.ZERO;
            BigDecimal taxable=lineAmount.subtract(discountShare).max(BigDecimal.ZERO).setScale(2,RoundingMode.HALF_UP);
            BigDecimal taxShare=netGoods.signum()>0?tax.multiply(taxable).divide(netGoods,2,RoundingMode.HALF_UP):BigDecimal.ZERO;
            var line=new LinkedHashMap<String,Object>(); line.put("orderItemId",Objects.toString(item.get("_id"),"")); line.put("product",item.get("product")); line.put("name",item.get("name"));
            if(item.get("size")!=null)line.put("size",item.get("size")); if(item.get("color")!=null)line.put("color",item.get("color"));
            if(item.get("image")!=null)line.put("image",item.get("image")); line.put("quantity",quantity); line.put("unitPrice",price);
            line.put("discount",discountShare); line.put("taxableAmount",taxable); line.put("taxAmount",taxShare); line.put("lineTotal",taxable.add(taxShare)); result.add(line);
        }
        return result;
    }
    Map<String,Object> invoiceForOrder(String id,Jwt jwt) { return invoice(id,jwt); }
    Map<String,Object> getInvoice(String id,Jwt jwt) {
        Map<String,Object> doc=record("invoices",id); access(orders.get(Objects.toString(doc.get("order"))),jwt); return doc;
    }
    @Transactional Map<String,Object> createReturn(String orderId,BillingRequests.CreateReturn dto,Jwt jwt) {
        Order o=orders.get(orderId); access(o,jwt);
        if(!Set.of("delivered","return_requested","returned","refund_initiated").contains(o.status)) throw ApiError.bad("Returns are only allowed after the order is delivered");
        Map<String,Object> paymentConfig=payments.config(serviceToken);
        int returnWindowDays=Math.max(1,Integer.parseInt(Objects.toString(paymentConfig.get("returnWindowDays"),"7")));
        if(o.sellerId!=null) {
            Object sellerDays=identity.seller(o.sellerId,serviceToken).get("returnWindowDays");
            if(sellerDays!=null) returnWindowDays=Math.max(1,Integer.parseInt(Objects.toString(sellerDays)));
        }
        Object delivered=o.data.get("deliveredAt"); Instant deliveredAt=null;
        try { if(delivered!=null) deliveredAt=Instant.parse(Objects.toString(delivered)); else if(o.updatedAt!=null) deliveredAt=o.updatedAt; else if(o.createdAt!=null) deliveredAt=o.createdAt; } catch(Exception ignored) { }
        if(deliveredAt!=null&&Duration.between(deliveredAt,Instant.now()).toDays()>returnWindowDays) throw ApiError.bad("The return window of "+returnWindowDays+" day(s) for this order has expired.");
        var lineItems=o.data.get("items") instanceof List<?> l ? l : List.of();
        Map<String,Integer> used=new HashMap<>();
        for(var r:db.query("select data from returns where order_id=? and status not in ('rejected','cancelled')",(rs,n)->parse(rs.getObject(1)),orderId)) {
            Object its=r.get("items"); if(its instanceof List<?> list) for(Object value:list) if(value instanceof Map<?,?> m) used.merge(Objects.toString(m.get("orderItemId"),""),Integer.parseInt(Objects.toString(m.get("quantity"),"0")),Integer::sum);
        }
        var requested=new ArrayList<Map<String,Object>>(); BigDecimal estimated=BigDecimal.ZERO; Map<String,Integer> requestedQty=new HashMap<>();
        for(var req:dto.items()) {
            Map<String,Object> item=null;
            for(Object value:lineItems) if(value instanceof Map<?,?> m && (req.orderItemId().equals(Objects.toString(m.get("_id"),"")) || req.orderItemId().equals(Objects.toString(m.get("product"),"")))) { item=(Map<String,Object>)m; break; }
            if(item==null) throw ApiError.bad("Order item not found on this order");
            String itemId=Objects.toString(item.get("_id"),req.orderItemId()); int qty=Integer.parseInt(Objects.toString(item.get("quantity"),"0"));
            int remain=Math.max(0,qty-used.getOrDefault(itemId,0)); if(req.quantity()>remain) throw ApiError.bad("Only "+remain+" unit(s) can still be returned");
            requestedQty.merge(itemId,req.quantity(),Integer::sum);
            BigDecimal price=money(item.get("price")); BigDecimal amount=price.multiply(BigDecimal.valueOf(req.quantity())).setScale(2,RoundingMode.HALF_UP);
            var row=new LinkedHashMap<String,Object>(); row.put("orderItemId",itemId); row.put("product",item.get("product")); row.put("name",item.get("name")); row.put("size",item.get("size")); row.put("color",item.get("color")); row.put("image",item.get("image"));
            row.put("quantity",req.quantity()); row.put("unitPrice",price); row.put("lineAmount",amount); requested.add(row);
        }
        boolean full=true; for(Object value:lineItems) if(value instanceof Map<?,?> item) { String itemId=Objects.toString(item.get("_id"),""); full &= Integer.parseInt(Objects.toString(item.get("quantity"),"0"))-used.getOrDefault(itemId,0)==requestedQty.getOrDefault(itemId,0); }
        BigDecimal subtotal=money(o.data.get("subtotal")),discount=money(o.data.get("discountAmount")),tax=money(o.data.get("tax")),netGoods=subtotal.subtract(discount).max(BigDecimal.ZERO);
        for(Map<String,Object> row:requested) {
            BigDecimal unit=money(row.get("unitPrice")),lineAmount=unit.multiply(BigDecimal.valueOf(Integer.parseInt(Objects.toString(row.get("quantity"))))).setScale(2,RoundingMode.HALF_UP);
            Map<String,Object> item=null; for(Object value:lineItems) if(value instanceof Map<?,?> m && Objects.equals(Objects.toString(m.get("_id"),""),row.get("orderItemId"))) { item=(Map<String,Object>)m; break; }
            BigDecimal lineTotal=money(item==null?null:item.get("total")); if(lineTotal.signum()==0&&item!=null) lineTotal=unit.multiply(BigDecimal.valueOf(Integer.parseInt(Objects.toString(item.get("quantity"),"0"))));
            int orderedQuantity=Math.max(1,Integer.parseInt(Objects.toString(item==null?null:item.get("quantity"),"1")));
            BigDecimal ratio=BigDecimal.valueOf(Integer.parseInt(Objects.toString(row.get("quantity")))).divide(BigDecimal.valueOf(orderedQuantity),8,RoundingMode.HALF_UP);
            BigDecimal share=subtotal.signum()>0?lineTotal.multiply(ratio).divide(subtotal,8,RoundingMode.HALF_UP):BigDecimal.ZERO;
            BigDecimal discountShare=discount.multiply(share).setScale(2,RoundingMode.HALF_UP), taxable=lineAmount.subtract(discountShare).max(BigDecimal.ZERO).setScale(2,RoundingMode.HALF_UP);
            BigDecimal taxShare=netGoods.signum()>0?tax.multiply(taxable).divide(netGoods,2,RoundingMode.HALF_UP):tax.multiply(share).setScale(2,RoundingMode.HALF_UP);
            BigDecimal refund=taxable.add(taxShare).setScale(2,RoundingMode.HALF_UP); row.put("discountShare",discountShare); row.put("taxableAmount",taxable); row.put("taxShare",taxShare); row.put("refundAmount",refund); estimated=estimated.add(refund);
        }
        BigDecimal shippingRefund=BigDecimal.ZERO;
        if(full) {
            Integer prior=db.queryForObject("select count(*) from returns where order_id=? and status in ('received','refunded') and coalesce((data->>'shippingRefund')::numeric,0)>0",Integer.class,orderId);
            if(prior==null||prior==0) shippingRefund=money(o.data.get("deliveryFee"));
            estimated=estimated.add(shippingRefund);
        }
        Map<String,Object> invoice=invoice(orderId,jwt);
        var profile=new LinkedHashMap<String,Object>(); profile.put("returnNumber",nextNumber("RET")); profile.put("order",orderId); profile.put("invoice",invoice.get("_id")); profile.put("customer",o.customerId); profile.put("seller",o.sellerId);
        profile.put("items",requested); profile.put("reason",dto.reason()); profile.put("comments",dto.comments()); profile.put("status","requested"); profile.put("estimatedRefund",estimated); profile.put("shippingRefund",shippingRefund); profile.put("isFullOrderReturn",full); profile.put("requestedAt",Instant.now());
        String id=Ids.create(); Instant now=Instant.now(); db.update("insert into returns(id,order_id,status,data,created_at,updated_at) values (?,?,?,?::jsonb,?,?)",id,orderId,"requested",serialize(profile),now,now);
        if(full) orders.advance(orderId,o.sagaState,o.sagaState,"return_requested",Map.of("returnReason",dto.reason()),jwt.getSubject(),"order.return.requested");
        return record("returns",id);
    }
    List<Map<String,Object>> listReturns(Jwt jwt,String status,String orderId) {
        String role=actorRole(jwt); if(!Set.of("customer","seller","admin","superadmin").contains(role)) throw ApiError.forbidden("Access denied");
        StringBuilder sql=new StringBuilder("select r.id from returns r join orders o on o.id=r.order_id where 1=1"); var args=new ArrayList<Object>();
        if(status!=null&&!status.isBlank()){sql.append(" and r.status=?");args.add(status);} if(orderId!=null&&!orderId.isBlank()){sql.append(" and r.order_id=?");args.add(orderId);}
        if("customer".equals(role)){sql.append(" and o.customer_id=?");args.add(jwt.getSubject());} if("seller".equals(role)){sql.append(" and o.seller_id=?");args.add(jwt.getSubject());}
        sql.append(" order by r.created_at desc"); return db.query(sql.toString(),(rs,n)->enrichReturn(record("returns",rs.getString(1))),args.toArray());
    }
    Map<String,Object> getReturn(String id,Jwt jwt) { Map<String,Object> ret=record("returns",id); access(orders.get(Objects.toString(ret.get("order"))),jwt); return enrichReturn(ret); }
    private Map<String,Object> enrichReturn(Map<String,Object> ret) {
        String id=Objects.toString(ret.get("_id"));
        var refunds=db.query("select id,data,created_at from return_refunds where return_id=?",(rs,n)->{
            Map<String,Object> refund=parse(rs.getObject("data")); refund.put("_id",rs.getString("id")); refund.put("id",rs.getString("id")); refund.put("createdAt",rs.getTimestamp("created_at").toInstant()); return refund;
        },id);
        var notes=db.query("select id from credit_notes where return_id=?",(rs,n)->record("credit_notes",rs.getString(1)),id);
        ret.put("refund",refunds.isEmpty()?null:refunds.getFirst()); ret.put("creditNote",notes.isEmpty()?null:notes.getFirst()); return ret;
    }
    @Transactional Map<String,Object> transitionReturn(String id,String action,String note,String condition,Jwt jwt) {
        Map<String,Object> ret=record("returns",id); Order o=orders.get(Objects.toString(ret.get("order"))); access(o,jwt);
        String status=Objects.toString(ret.get("status")); Map<String,Object> data=new LinkedHashMap<>(ret);
        switch(action) {
            case "cancel" -> { if(!"requested".equals(status)) throw ApiError.bad("Only pending return requests can be cancelled"); data.put("status","cancelled"); data.put("reviewNote","Cancelled by requester"); data.put("rejectedAt",Instant.now()); }
            case "approve" -> { staffAccess(jwt); if(!"requested".equals(status)) throw ApiError.bad("Only requested returns can be approved"); data.put("status","approved"); data.put("approvedAt",Instant.now()); data.put("reviewedBy",jwt.getSubject()); data.put("reviewNote",note); }
            case "reject" -> { staffAccess(jwt); if(!"requested".equals(status)) throw ApiError.bad("Only requested returns can be rejected"); data.put("status","rejected"); data.put("rejectedAt",Instant.now()); data.put("reviewedBy",jwt.getSubject()); data.put("reviewNote",note); }
            case "received" -> {
                staffAccess(jwt); if(!"approved".equals(status)) throw ApiError.bad("Return must be approved before items can be marked received");
                String itemCondition=condition==null?"good":condition; data.put("status","received"); data.put("receivedAt",Instant.now()); data.put("reviewNote",note); data.put("condition",itemCondition);
                Object rawItems=data.get("items");
                if("good".equals(itemCondition)&&rawItems instanceof List<?> list) {
                    var restock=new ArrayList<Map<String,Object>>();
                    for(Object value:list) if(value instanceof Map<?,?> item && item.get("product")!=null) restock.add(Map.of("product",item.get("product"),"quantity",Integer.parseInt(Objects.toString(item.get("quantity"),"1")),"size",Objects.toString(item.get("size"),""),"color",Objects.toString(item.get("color"),"")));
                    if(!restock.isEmpty()) catalog.restoreReturn(id,restock,serviceToken);
                }
            }
            default -> throw ApiError.bad("Unsupported return action");
        }
        String next=Objects.toString(data.get("status")); data.remove("id"); data.remove("_id"); data.remove("createdAt"); data.remove("updatedAt");
        db.update("update returns set status=?,data=?::jsonb,updated_at=now() where id=?",next,serialize(data),id);
        if("received".equals(action)) {
            Map<String,Object> updated=record("returns",id);
            Map<String,Object> invoice=invoice(Objects.toString(updated.get("order")),jwt);
            ensureCreditNote(o,updated,invoice,null);
        }
        if("cancel".equals(action)||"reject".equals(action)) restoreOrderAfterReturnClosed(o,jwt);
        return record("returns",id);
    }
    private void restoreOrderAfterReturnClosed(Order order,Jwt jwt) {
        Integer open=db.queryForObject("select count(*) from returns where order_id=? and status in ('requested','approved','received')",Integer.class,order.id);
        if(open!=null&&open==0&&"return_requested".equals(order.status)) orders.advance(order.id,order.sagaState,order.sagaState,"delivered",Map.of(),jwt.getSubject(),"order.status.updated");
    }
    private Map<String,Object> ensureCreditNote(Order order,Map<String,Object> ret,Map<String,Object> invoice,String refundId) {
        String returnId=Objects.toString(ret.get("_id"));
        var existing=db.query("select id from credit_notes where return_id=?",(r,n)->r.getString(1),returnId);
        if(!existing.isEmpty()) {
            if(refundId!=null) {
                Map<String,Object> prior=record("credit_notes",existing.getFirst()); prior.put("refund",refundId);
                db.update("update credit_notes set data=?::jsonb where id=?",serialize(withoutMeta(prior)),existing.getFirst());
            }
            return record("credit_notes",existing.getFirst());
        }
        var data=new LinkedHashMap<String,Object>(); data.put("creditNoteNumber",nextNumber("CN")); data.put("creditNoteDate",Instant.now()); data.put("order",order.id); data.put("invoice",invoice.get("_id"));
        data.put("returnRequest",returnId); data.put("refund",refundId); data.put("customer",order.customerId); data.put("originalInvoiceNumber",invoice.get("invoiceNumber"));
        data.put("originalInvoiceDate",invoice.get("invoiceDate")); data.put("businessName",invoice.get("businessName")); data.put("businessAddress",invoice.get("businessAddress")); data.put("gstin",invoice.get("gstin"));
        data.put("customerName",order.data.get("customerName")); data.put("customerPhone",order.data.get("customerPhone")); data.put("billingAddress",order.data.get("deliveryAddress"));
        Object items=ret.get("items"); data.put("items",items==null?List.of():items); data.put("discountAmount",sum(items,"discountShare")); data.put("taxableAmount",sum(items,"taxableAmount"));
        data.put("tax",sum(items,"taxShare")); data.put("shippingRefund",ret.getOrDefault("shippingRefund",0)); data.put("creditAmount",ret.getOrDefault("estimatedRefund",0)); data.put("reason",ret.get("reason"));
        String noteId=Ids.create(); db.update("insert into credit_notes(id,order_id,return_id,number,data,created_at) values (?,?,?,?,?::jsonb,now()) on conflict(return_id) do nothing",noteId,order.id,returnId,data.get("creditNoteNumber"),serialize(data));
        String winner=db.queryForObject("select id from credit_notes where return_id=?",String.class,returnId); return record("credit_notes",winner);
    }
    private BigDecimal sum(Object value,String key) {
        if(!(value instanceof List<?> rows)) return BigDecimal.ZERO.setScale(2); BigDecimal result=BigDecimal.ZERO;
        for(Object row:rows) if(row instanceof Map<?,?> m) result=result.add(money(m.get(key)));
        return result.setScale(2,RoundingMode.HALF_UP);
    }
    @Transactional Map<String,Object> processRefund(String id,Jwt jwt) {
        staffAccess(jwt); Map<String,Object> ret=record("returns",id); Order order=orders.get(Objects.toString(ret.get("order"))); access(order,jwt);
        if(!"received".equals(ret.get("status"))) throw ApiError.bad("Refund can start only after the returned product is received");
        db.query("select pg_advisory_xact_lock(hashtext(?))",rs -> {},"return-refund:"+id);
        Integer count=db.queryForObject("select count(*) from return_refunds where return_id=?",Integer.class,id);
        if(count!=null&&count>0) throw ApiError.bad("A refund has already been processed for this return");
        BigDecimal amount=money(ret.get("estimatedRefund")); if(amount.signum()<=0) throw ApiError.bad("Refund amount must be greater than zero");
        String paymentMethod=Objects.toString(order.data.get("paymentMethod"),"cod").toLowerCase(Locale.ROOT);
        Map<String,Object> gateway=Set.of("online","upi","card","cashfree").contains(paymentMethod)
            ? payments.refund(Map.of("orderId",order.id,"amount",amount,"refundId",id,"note",Objects.toString(ret.get("reason"),"Return refund")),serviceToken)
            : Map.of("skipped",true,"settled",false,"reason","Order was not paid through Cashfree");
        Map<String,Object> invoice=invoice(order.id,jwt);
        var refund=new LinkedHashMap<String,Object>(); refund.put("refundNumber",nextNumber("RFD")); refund.put("order",order.id); refund.put("returnRequest",id); refund.put("invoice",invoice.get("_id"));
        refund.put("originalPaymentId",order.data.get("paymentId")); refund.put("amount",amount); refund.put("currency","INR"); refund.put("status","processed"); refund.put("method",order.data.get("paymentMethod")); refund.put("idempotencyKey","return:"+id);
        var gatewayDetails=new LinkedHashMap<String,Object>(); gatewayDetails.put("skipped",gateway.get("skipped")); gatewayDetails.put("reason",gateway.get("reason"));
        gatewayDetails.put("refundId",gateway.get("refundId")); gatewayDetails.put("cfRefundId",gateway.get("cfRefundId")); gatewayDetails.put("status",gateway.get("status"));
        var details=new LinkedHashMap<String,Object>(); details.put("lines",ret.getOrDefault("items",List.of())); details.put("shippingRefund",ret.getOrDefault("shippingRefund",0)); details.put("cashfree",gatewayDetails); refund.put("details",details);
        String refundId=Ids.create(); db.update("insert into return_refunds(id,return_id,order_id,data,created_at) values (?,?,?,?,now())",refundId,id,order.id,serialize(refund)); refund.put("_id",refundId); refund.put("id",refundId);
        Map<String,Object> creditNote=ensureCreditNote(order,ret,invoice,refundId);
        ret.put("status","refunded"); ret.put("refundedAt",Instant.now()); ret.put("refund",refund); db.update("update returns set status='refunded',data=?::jsonb,updated_at=now() where id=?",serialize(withoutMeta(ret)),id);
        if(allOrderItemsReturned(order)&&Boolean.TRUE.equals(order.data.get("isPaid"))) orders.advance(order.id,order.sagaState,order.sagaState,"refunded",Map.of("refundedAt",Instant.now().toString()),jwt.getSubject(),"order.status.updated");
        return Map.of("refund",refund,"creditNote",creditNote,"returnRequest",record("returns",id));
    }
    private Map<String,Object> withoutMeta(Map<String,Object> src) { var clean=new LinkedHashMap<>(src); clean.remove("_id");clean.remove("id");clean.remove("createdAt");clean.remove("updatedAt");clean.remove("refund");return clean; }
    private boolean allOrderItemsReturned(Order order) {
        Object source=order.data.get("items"); if(!(source instanceof List<?> ordered)||ordered.isEmpty())return false;
        var quantities=new HashMap<String,Integer>();
        for(Map<String,Object> ret:db.query("select data from returns where order_id=? and status not in ('rejected','cancelled')",(rs,n)->parse(rs.getObject(1)),order.id))
            if(ret.get("items") instanceof List<?> items) for(Object value:items) if(value instanceof Map<?,?> item) quantities.merge(Objects.toString(item.get("orderItemId"),""),Integer.parseInt(Objects.toString(item.get("quantity"),"0")),Integer::sum);
        for(Object value:ordered) if(value instanceof Map<?,?> item && quantities.getOrDefault(Objects.toString(item.get("_id"),""),0)<Integer.parseInt(Objects.toString(item.get("quantity"),"0"))) return false;
        return true;
    }
    List<Map<String,Object>> history(String orderId,Jwt jwt) { Order o=orders.get(orderId); access(o,jwt); return orders.history(orderId); }
    List<Map<String,Object>> listCreditNotes(String orderId,Jwt jwt) { Order o=orders.get(orderId); access(o,jwt); return db.query("select id from credit_notes where order_id=? order by created_at desc",(r,n)->record("credit_notes",r.getString(1)),orderId); }
    Map<String,Object> getCreditNote(String id,Jwt jwt) { Map<String,Object> note=record("credit_notes",id); access(orders.get(Objects.toString(note.get("order"))),jwt); return note; }
}

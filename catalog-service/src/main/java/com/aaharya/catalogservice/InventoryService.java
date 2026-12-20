package com.aaharya.catalogservice;

import com.aaharya.security.ApiError;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;

@Service
class InventoryService {
    private final CatalogRepository products;
    private final ReservationRepository reservations;
    private final JdbcTemplate jdbc;
    InventoryService(CatalogRepository products,ReservationRepository reservations,JdbcTemplate jdbc) {
        this.products=products; this.reservations=reservations; this.jdbc=jdbc;
    }
    private void lock(String key) { jdbc.query("select pg_advisory_xact_lock(hashtext(?))",rs -> {},key); }
    private static boolean matches(Object actual,Object expected) {
        return expected == null || expected.toString().isBlank() ||
            actual != null && actual.toString().trim().equalsIgnoreCase(expected.toString().trim());
    }
    private static int quantity(Map<String,Object> item) {
        Object q=item.get("quantity");
        if (!(q instanceof Number n) || n.intValue()<1 || n.doubleValue()!=n.intValue()) throw ApiError.bad("Invalid quantity");
        return n.intValue();
    }
    @SuppressWarnings("unchecked")
    private void adjust(CatalogEntry e,Map<String,Object> item,int direction) {
        int delta=quantity(item)*direction;
        Object color=item.get("color"), size=item.get("size");
        Object rows=e.data.get("colourVariants");
        boolean applied=false;
        if (rows instanceof List<?> colors && !colors.isEmpty()) {
            for (Object o:colors) {
                Map<String,Object> c=(Map<String,Object>)o;
                if (!matches(c.get("color"),color)) continue;
                if (c.get("sizeStocks") instanceof List<?> sizes) for (Object s:sizes) {
                    Map<String,Object> r=(Map<String,Object>)s;
                    if (!matches(r.get("size"),size)) continue;
                    int stock=((Number)r.getOrDefault("stock",0)).intValue();
                    if (stock+delta<0) throw ApiError.conflict("Insufficient stock");
                    r.put("stock",stock+delta); applied=true;
                }
            }
            int total=0;
            for (Object o:colors) {
                Object stocks=((Map<?,?>)o).get("sizeStocks");
                if (stocks instanceof List<?> list) for (Object s:list) total+=((Number)((Map<?,?>)s).get("stock")).intValue();
            }
            e.stock=total; e.data.put("stock",total);
            if (e.data.get("variants") instanceof List<?> variants) for (Object o:variants) {
                Map<String,Object> v=(Map<String,Object>)o;
                if (matches(v.get("color"),color) && matches(v.get("size"),size) && (color!=null || size!=null)) {
                    int stock=((Number)v.getOrDefault("stock",0)).intValue();
                    v.put("stock",Math.max(0,stock+delta));
                }
            }
        } else if (e.data.get("variants") instanceof List<?> variants && !variants.isEmpty() && (color!=null || size!=null)) {
            for (Object o:variants) {
                Map<String,Object> v=(Map<String,Object>)o;
                if (matches(v.get("color"),color) && matches(v.get("size"),size)) {
                    int stock=((Number)v.getOrDefault("stock",0)).intValue();
                    if (stock+delta<0) throw ApiError.conflict("Insufficient stock");
                    v.put("stock",stock+delta); applied=true; break;
                }
            }
            int total=0;
            for (Object o:variants) total+=((Number)((Map<?,?>)o).getOrDefault("stock",null)).intValue();
            e.stock=total; e.data.put("stock",total);
        } else {
            if (e.stock+delta<0) throw ApiError.conflict("Insufficient stock");
            e.stock+=delta; e.data.put("stock",e.stock); applied=true;
        }
        if (!applied) throw ApiError.conflict("Selected variant is unavailable");
        products.save(e);
    }
    private void apply(List<Map<String,Object>> items,int direction) {
        for (Map<String,Object> item:items.stream().sorted(Comparator.comparing(i -> Objects.toString(i.get("product"),""))).toList()) {
            String id=Objects.toString(item.get("product"),"");
            CatalogEntry e=products.lockProduct(id).orElseThrow(() -> CatalogService.missing("product",id));
            adjust(e,item,direction);
        }
    }
    @Transactional
    Map<String,Object> reserve(String id,List<Map<String,Object>> items) {
        if (id == null || id.length()>100 || items==null || items.isEmpty()) throw ApiError.bad("Invalid reservation");
        lock("reservation:"+id);
        Reservation existing=reservations.findById(id).orElse(null);
        if (existing!=null) {
            if (!existing.items.equals(items)) throw ApiError.conflict("Reservation key already used");
            return Map.of("operationId",id,"state",existing.state,"expiresAt",existing.expiresAt);
        }
        apply(items,-1);
        Reservation r=new Reservation(); r.operationId=id; r.items=items; r.state="reserved";
        r.createdAt=Instant.now(); r.expiresAt=r.createdAt.plusSeconds(900); reservations.save(r);
        return Map.of("operationId",id,"state",r.state,"expiresAt",r.expiresAt);
    }
    @Transactional
    Map<String,Object> transition(String id,String target) {
        lock("reservation:"+id);
        Reservation r=reservations.findById(id).orElseThrow(() -> new ApiError(404,"Not Found","Reservation not found"));
        if (r.state.equals(target)) return Map.of("operationId",id,"state",r.state);
        if (!r.state.equals("reserved") && !(r.state.equals("committed") && target.equals("released"))) throw ApiError.conflict("Reservation already finalized");
        if ("committed".equals(target) && !r.expiresAt.isAfter(Instant.now())) throw ApiError.conflict("Reservation expired");
        if ("released".equals(target)) apply(r.items,1);
        else if (!"committed".equals(target)) throw ApiError.bad("Invalid transition");
        r.state=target;
        return Map.of("operationId",id,"state",r.state);
    }
    @Transactional
    Map<String,Object> restoreReturn(String returnId,List<Map<String,Object>> items) {
        String operation="return:"+returnId;
        if(returnId==null||returnId.isBlank()||returnId.length()>80||items==null||items.isEmpty()) throw ApiError.bad("Invalid return stock restoration");
        lock("reservation:"+operation);
        Reservation existing=reservations.findById(operation).orElse(null);
        if(existing!=null) {
            if(!existing.items.equals(items)) throw ApiError.conflict("Return stock operation key already used");
            return Map.of("operationId",operation,"state",existing.state);
        }
        apply(items,1);
        Reservation restored=new Reservation(); restored.operationId=operation; restored.items=items; restored.state="returned"; restored.createdAt=Instant.now(); restored.expiresAt=Instant.now(); reservations.save(restored);
        return Map.of("operationId",operation,"state",restored.state);
    }
    @Scheduled(fixedDelayString="${app.inventory-expiry-delay-ms:30000}")
    @Transactional
    void releaseExpiredReservations() {
        Instant now=Instant.now();
        for(Reservation candidate:reservations.findByStateAndExpiresAtBefore("reserved",now)) {
            lock("reservation:"+candidate.operationId);
            Reservation current=reservations.findById(candidate.operationId).orElse(null);
            if(current==null||!"reserved".equals(current.state)||current.expiresAt.isAfter(now)) continue;
            apply(current.items,1); current.state="expired"; reservations.save(current);
        }
    }
}

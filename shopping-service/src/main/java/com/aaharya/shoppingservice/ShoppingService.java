package com.aaharya.shoppingservice;

import com.aaharya.security.ApiError;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ShoppingService {
    private final CouponRepository coupons;
    private final JdbcTemplate db;
    private final CatalogClient catalog;
    private final IdentityClient identity;
    private final String token;
    ShoppingService(CouponRepository coupons,JdbcTemplate db,CatalogClient catalog,IdentityClient identity,
                    @Value("${app.service-token}") String token) {
        this.coupons=coupons; this.db=db; this.catalog=catalog; this.identity=identity; this.token=token;
    }
    private void lock(String key) { db.query("select pg_advisory_xact_lock(hashtext(?))",rs -> {},key); }
    private void permission(Jwt jwt) {
        if (jwt==null) throw ApiError.unauthorized("Authentication is required");
        String role=jwt.getClaimAsString("role");
        if (Set.of("admin","superadmin").contains(role)) return;
        if (!"seller".equals(role)) throw ApiError.forbidden("Access denied");
        var a=identity.authorization(jwt.getSubject(),token);
        if (!Boolean.TRUE.equals(a.get("active")) || !"seller".equals(a.get("role"))) throw ApiError.forbidden("Vendor account is not active");
        if (!(a.get("permissions") instanceof List<?> p) || !p.contains("coupons:write")) throw ApiError.forbidden("Your vendor account does not have this permission");
    }
    private Coupon coupon(String id) {
        return coupons.findById(id).orElseThrow(() -> new ApiError(404,"Not Found","Coupon with ID "+id+" not found"));
    }
    private Map<String,Object> view(Coupon c) {
        var m=new LinkedHashMap<String,Object>();
        m.put("_id",c.id); m.put("code",c.code); m.put("discountType",c.discountType); m.put("discountValue",c.discountValue);
        m.put("minOrderValue",c.minOrderValue); m.put("usageLimit",c.usageLimit); m.put("usedCount",c.usedCount);
        m.put("isActive",c.active); m.put("createdAt",c.createdAt); m.put("updatedAt",c.updatedAt);
        if (c.description!=null) m.put("description",c.description);
        if (c.maxDiscount!=null) m.put("maxDiscount",c.maxDiscount);
        if (c.validFrom!=null) m.put("validFrom",c.validFrom);
        if (c.validUntil!=null) m.put("validUntil",c.validUntil);
        return m;
    }
    private BigDecimal amount(Object value,String field) {
        try {
            if (!(value instanceof Number)) throw new IllegalArgumentException();
            BigDecimal n=new BigDecimal(value.toString()); if (n.signum()<0) throw new IllegalArgumentException(); return n;
        } catch (Exception e) { throw ApiError.bad("Invalid "+field); }
    }
    private Instant date(Object value) {
        if (value==null) return null;
        try { return Instant.parse(value.toString()); } catch (Exception e) { throw ApiError.bad("Invalid date"); }
    }
    @Transactional
    Map<String,Object> save(String id,Map<String,Object> data,Jwt jwt) {
        permission(jwt);
        Set<String> allowed=Set.of("code","description","discountType","discountValue","minOrderValue","maxDiscount","usageLimit","usedCount","validFrom","validUntil","isActive");
        for (String key:data.keySet()) if (!allowed.contains(key)) throw ApiError.bad("property "+key+" should not exist");
        Coupon c=id==null ? new Coupon() : coupon(id);
        if (data.containsKey("code")) c.code=Objects.toString(data.get("code"),"").toUpperCase(Locale.ROOT);
        if (data.containsKey("description")) c.description=Objects.toString(data.get("description"),null);
        if (data.containsKey("discountType")) c.discountType=Objects.toString(data.get("discountType"),"");
        if (data.containsKey("discountValue")) c.discountValue=amount(data.get("discountValue"),"discountValue");
        if (data.containsKey("minOrderValue")) c.minOrderValue=amount(data.get("minOrderValue"),"minOrderValue");
        if (data.containsKey("maxDiscount")) c.maxDiscount=data.get("maxDiscount")==null ? null : amount(data.get("maxDiscount"),"maxDiscount");
        if (data.containsKey("usageLimit")) c.usageLimit=amount(data.get("usageLimit"),"usageLimit").intValueExact();
        if (data.containsKey("usedCount")) c.usedCount=amount(data.get("usedCount"),"usedCount").intValueExact();
        if (data.containsKey("validFrom")) c.validFrom=date(data.get("validFrom"));
        if (data.containsKey("validUntil")) c.validUntil=date(data.get("validUntil"));
        if (data.containsKey("isActive")) {
            if (!(data.get("isActive") instanceof Boolean b)) throw ApiError.bad("Invalid isActive");
            c.active=b;
        }
        if (c.code==null || c.code.isBlank() || !Set.of("percent","fixed").contains(Objects.toString(c.discountType,"")) || c.discountValue==null)
            throw ApiError.bad("code, discountType and discountValue are required");
        try { coupons.saveAndFlush(c); } catch (DataIntegrityViolationException e) { throw ApiError.conflict("Coupon already exists"); }
        return view(c);
    }
    @Transactional(readOnly=true)
    List<Map<String,Object>> all(boolean inactive) {
        return coupons.findAll().stream().filter(c -> inactive || c.active)
            .sorted(Comparator.comparing((Coupon c) -> c.createdAt).reversed()).map(this::view).toList();
    }
    @Transactional(readOnly=true)
    Map<String,Object> one(String id) { return view(coupon(id)); }
    @Transactional
    Map<String,Object> delete(String id,Jwt jwt) { permission(jwt); coupons.delete(coupon(id)); return Map.of("message","Coupon deleted successfully"); }
    private Map<String,Object> validation(Coupon c,BigDecimal total) {
        if (!c.active) throw ApiError.bad("Invalid or inactive coupon code");
        if (c.usedCount>=c.usageLimit) throw ApiError.bad("This coupon has reached its usage limit");
        Instant now=Instant.now();
        if (c.validFrom!=null && now.isBefore(c.validFrom)) throw ApiError.bad("This coupon is not yet valid");
        if (c.validUntil!=null && now.isAfter(c.validUntil)) throw ApiError.bad("This coupon has expired");
        if (total.compareTo(c.minOrderValue)<0) throw ApiError.bad("Minimum order value of ₹"+c.minOrderValue.stripTrailingZeros().toPlainString()+" required for this coupon");
        BigDecimal discount=c.discountType.equals("percent") ?
            total.multiply(c.discountValue).divide(BigDecimal.valueOf(100),0,RoundingMode.HALF_UP) : c.discountValue;
        if (c.discountType.equals("percent") && c.maxDiscount!=null && c.maxDiscount.signum()>0) discount=discount.min(c.maxDiscount);
        var result=new LinkedHashMap<String,Object>();
        result.put("valid",true); result.put("code",c.code); result.put("discountType",c.discountType); result.put("discountValue",c.discountValue);
        if (c.maxDiscount!=null) result.put("maxDiscount",c.maxDiscount);
        result.put("discountAmount",discount.min(total)); return result;
    }
    @Transactional(readOnly=true)
    Map<String,Object> validate(String code,BigDecimal total) {
        Coupon c=coupons.findByCode(Objects.toString(code,"").toUpperCase(Locale.ROOT))
            .orElseThrow(() -> ApiError.bad("Invalid or inactive coupon code"));
        return validation(c,total);
    }
    @Transactional
    Map<String,Object> redeem(String operation,String code,BigDecimal total,boolean reverse) {
        lock("redemption:"+operation);
        var rows=db.queryForList("select code,state from coupon_redemptions where operation_id=?",operation);
        if (!rows.isEmpty()) {
            var row=rows.getFirst();
            if (!Objects.equals(row.get("code"),code.toUpperCase(Locale.ROOT))) throw ApiError.conflict("Redemption key already used");
            if (reverse && "redeemed".equals(row.get("state"))) {
                Coupon c=coupons.findLockedByCode(code.toUpperCase(Locale.ROOT)).orElseThrow(() -> ApiError.bad("Invalid coupon"));
                c.usedCount=Math.max(0,c.usedCount-1);
                db.update("update coupon_redemptions set state='released' where operation_id=?",operation);
            }
            return Map.of("state",reverse ? "released" : row.get("state"));
        }
        if (reverse) return Map.of("state","absent");
        String normalized=code.toUpperCase(Locale.ROOT);
        Coupon c=coupons.findLockedByCode(normalized).orElseThrow(() -> ApiError.bad("Invalid or inactive coupon code"));
        validation(c,total); c.usedCount++;
        db.update("insert into coupon_redemptions(operation_id,code,state,created_at) values (?,?,'redeemed',now())",operation,normalized);
        return Map.of("state","redeemed");
    }
    private void wishlistLock(String user,boolean create) {
        lock("wishlist:"+user);
        if(create) db.update("insert into wishlist_users(user_id) values (?) on conflict do nothing",user);
    }
    private Map<String,Object> wishlistView(String user) {
        var items=new ArrayList<Map<String,Object>>();
        for (var row:db.queryForList("select product_id,added_at from wishlist_items where user_id=? order by added_at",user)) {
            Object product=null;
            try { product=catalog.product(row.get("product_id").toString(),token); }
            catch (feign.FeignException.NotFound ignored) {}
            var item=new LinkedHashMap<String,Object>(); item.put("product",product); item.put("addedAt",row.get("added_at")); items.add(item);
        }
        return Map.of("user",user,"items",items);
    }
    @Transactional
    Map<String,Object> wishlist(String user,String product,String action) {
        wishlistLock(user,!"clear".equals(action));
        if ("get".equals(action)) return wishlistView(user);
        if ("clear".equals(action)) {
            if (db.queryForList("select user_id from wishlist_users where user_id=?",user).isEmpty())
                throw new ApiError(404,"Not Found","Wishlist not found");
            db.update("delete from wishlist_items where user_id=?",user);
            return Map.of("message","Wishlist cleared");
        }
        if (product==null || !product.matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid product ID");
        int deleted=0;
        if ("remove".equals(action) || "toggle".equals(action))
            deleted=db.update("delete from wishlist_items where user_id=? and product_id=?",user,product);
        boolean added=false;
        if ("add".equals(action) || ("toggle".equals(action) && deleted==0)) {
            db.update("insert into wishlist_items(user_id,product_id,added_at) values (?,?,now()) on conflict do nothing",user,product); added=true;
        }
        if ("toggle".equals(action)) return Map.of("isWishlisted",added);
        return wishlistView(user);
    }
}

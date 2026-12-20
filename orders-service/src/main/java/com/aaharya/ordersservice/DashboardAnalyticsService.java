package com.aaharya.ordersservice;

import com.aaharya.security.ApiError;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class DashboardAnalyticsService {
    private static final Set<String> EXCLUDED=Set.of("cancelled","refunded","returned");
    private static final List<String> STATUS_LABELS=List.of("placed","confirmed","packed","shipped","out_for_delivery","delivered","cancelled","returned");
    private final OrderStore orders;
    private final CatalogClient catalog;
    private final AnalyticsIdentityClient identities;
    private final TryOnAnalyticsClient tryOnClient;
    private final IdentityClient identity;
    private final String token;

    DashboardAnalyticsService(OrderStore orders,CatalogClient catalog,AnalyticsIdentityClient identities,
        TryOnAnalyticsClient tryOnClient,IdentityClient identity,@Value("${app.service-token}") String token) {
        this.orders=orders; this.catalog=catalog; this.identities=identities; this.tryOnClient=tryOnClient; this.identity=identity; this.token=token;
    }

    Map<String,Object> get(String fromText,String toText,String granularity,String requestedVendor,JwtActor actor) {
        String role=actor.role();
        if (!Set.of("superadmin","seller").contains(role)) throw ApiError.forbidden("Access denied");
        if (!Set.of("daily","weekly","monthly").contains(granularity)) throw ApiError.bad("Invalid granularity");
        String vendor=role.equals("seller")?actor.id():requestedVendor;
        if (vendor!=null && !vendor.matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid vendor ID");
        if (role.equals("seller")) {
            Map<String,Object> auth=identity.authorization(actor.id(),token);
            if (!Boolean.TRUE.equals(auth.get("active")) || !"seller".equals(auth.get("role"))) throw ApiError.forbidden("Vendor account is not active");
            if (!(auth.get("permissions") instanceof List<?> permissions) || !permissions.contains("analytics:read"))
                throw ApiError.forbidden("Your vendor account does not have this permission");
        }
        Range range=range(fromText,toText);
        long duration=Duration.between(range.from(),range.to()).toMillis()+1;
        Range previous=new Range(range.from().minusMillis(duration),range.from().minusMillis(1));
        var allOrders=orders.analytics(previous.from(),range.to(),vendor);
        var current=allOrders.stream().filter(o -> in(o,range)).toList();
        var prior=allOrders.stream().filter(o -> in(o,previous)).toList();
        var catalogData=catalog.analytics(vendor,token);
        var products=maps(catalogData.get("products")); var categories=maps(catalogData.get("categories"));
        var productMap=new HashMap<String,Map<String,Object>>();
        products.forEach(p -> productMap.put(str(p.get("id")),p));
        var categoryMap=new HashMap<String,String>(); categories.forEach(c -> categoryMap.put(str(c.get("id")),str(c.get("name"))));
        var users=identities.users(range.from(),range.to(),token);
        var tryOns=tryOnClient.tryOns(range.from(),range.to(),token);
        Set<String> vendorProducts=new HashSet<>(productMap.keySet());
        if (vendor!=null) tryOns=tryOns.stream().filter(t -> vendorProducts.contains(str(t.get("product")))).toList();

        List<String> buckets=buckets(range,granularity);
        List<Map<String,Object>> valid=current.stream().filter(o -> !EXCLUDED.contains(str(o.get("status")))).toList();
        List<Map<String,Object>> validPrior=prior.stream().filter(o -> !EXCLUDED.contains(str(o.get("status")))).toList();
        Map<String,Double> revenueByPeriod=series(buckets,valid,granularity,o -> number(o.get("totalAmount")),null);
        Map<String,Double> previousRevenue=series(buckets,validPrior,granularity,o -> number(o.get("totalAmount")),previous);
        Map<String,Double> ordersByPeriod=series(buckets,current,granularity,o -> 1.0,null);
        double revenue=valid.stream().mapToDouble(o -> number(o.get("totalAmount"))).sum();
        double previousTotal=validPrior.stream().mapToDouble(o -> number(o.get("totalAmount"))).sum();
        double validRevenue=valid.stream().mapToDouble(o -> number(o.get("totalAmount"))).sum();
        var status=new ArrayList<Map<String,Object>>();
        for (String label:STATUS_LABELS) status.add(pair(label,current.stream().filter(o -> label.equals(str(o.get("status")))).count()));

        var categorySales=new HashMap<String,Double>(); var colorSales=new HashMap<String,Double>();
        var productSales=new HashMap<String,Map<String,Object>>();
        for (var order:valid) for (var item:maps(order.get("items"))) {
            String productId=ref(item.get("product")); Map<String,Object> product=productMap.get(productId);
            String category=product==null?null:categoryMap.get(ref(product.get("category")));
            categorySales.merge(category==null?"Other":category,number(item.get("total")),Double::sum);
            Map<String,Object> sales=productSales.computeIfAbsent(productId,k->{var m=new LinkedHashMap<String,Object>();m.put("label",str(item.get("name"))==null?"Product":item.get("name"));m.put("quantity",0.0);m.put("revenue",0.0);return m;});
            sales.put("quantity",number(sales.get("quantity"))+number(item.get("quantity")));
            sales.put("revenue",number(sales.get("revenue"))+number(item.get("total")));
            String color=str(item.get("color")); color=color==null||color.trim().isEmpty()?"Not specified":color.trim();
            colorSales.merge(color,number(item.get("total")),Double::sum);
        }
        List<Map<String,Object>> topProducts=productSales.values().stream().sorted((a,b)->Double.compare(number(b.get("revenue")),number(a.get("revenue")))).limit(10).toList();
        Set<String> activeCustomers=new HashSet<>(); current.forEach(o -> activeCustomers.add(str(o.get("customer"))));
        Set<String> previousCustomers=new HashSet<>(orders.customerIdsBefore(range.from()));
        long returning=activeCustomers.stream().filter(previousCustomers::contains).count();
        long newCustomers=users.stream().filter(u -> in(u.get("createdAt"),range)).count();
        var growth=new ArrayList<Map<String,Object>>();
        for (String b:buckets) growth.add(pair(b,users.stream().filter(u -> b.equals(key(instant(u.get("createdAt")),granularity))).count()));
        var customerAnalytics=Map.<String,Object>of("newCustomers",newCustomers,"returningCustomers",returning,
            "activeCustomers",activeCustomers.size(),"growthOverTime",growth);

        long successful=current.stream().filter(o -> Boolean.TRUE.equals(o.get("isPaid"))).count();
        long pending=current.stream().filter(o -> !Boolean.TRUE.equals(o.get("isPaid")) && !"cancelled".equals(str(o.get("status")))).count();
        var methods=new HashMap<String,Double>();
        current.forEach(o -> methods.merge(str(o.get("paymentMethod"))==null?"COD":str(o.get("paymentMethod")),1.0,Double::sum));
        var payment=Map.<String,Object>of("successful",successful,"pending",pending,"failed",0,
            "failedNote","Payment failures are not stored by the current backend.","methods",top(methods));

        long totalStock=0,low=0,out=0; var fast=new ArrayList<Map<String,Object>>(); var slow=new ArrayList<Map<String,Object>>();
        for (var product:products) {
            double stock=number(product.get("stock")),sold=number(productSales.getOrDefault(str(product.get("id")),Map.of()).get("quantity"));
            totalStock+=Math.round(stock); if(stock>0&&stock<=5)low++; if(stock<=0)out++;
            var row=new LinkedHashMap<String,Object>(); row.put("label",product.get("name"));row.put("stock",stock);row.put("sold",sold);
            if(sold>0)fast.add(row); if(stock>0)slow.add(row);
        }
        fast.sort((a,b)->Double.compare(number(b.get("sold")),number(a.get("sold"))));
        slow.sort(Comparator.comparingDouble(a -> number(a.get("sold"))));
        var inventory=Map.<String,Object>of("totalStock",totalStock,"lowStockProducts",low,"outOfStockProducts",out,
            "fastMoving",fast.stream().limit(10).toList(),"slowMoving",slow.stream().limit(10).toList());

        var completed=tryOns.stream().filter(t -> "COMPLETED".equalsIgnoreCase(str(t.get("status")))).toList();
        var failed=tryOns.stream().filter(t -> "FAILED".equalsIgnoreCase(str(t.get("status")))).toList();
        long converted=completed.stream().filter(t -> current.stream().anyMatch(o -> str(t.get("user")).equals(str(o.get("customer"))) && maps(o.get("items")).stream().anyMatch(i -> ref(i.get("product")).equals(ref(t.get("product")))))).count();
        var tryOnPeriods=new ArrayList<Map<String,Object>>();
        for (String b:buckets) tryOnPeriods.add(pair(b,tryOns.stream().filter(t -> b.equals(key(instant(t.get("createdAt")),granularity))).count()));
        var tryOn=new LinkedHashMap<String,Object>();tryOn.put("total",tryOns.size());tryOn.put("successful",completed.size());tryOn.put("failed",failed.size());
        tryOn.put("perPeriod",tryOnPeriods);tryOn.put("addToCartConversion",null);tryOn.put("purchaseConversion",completed.isEmpty()?0:round(converted*100.0/completed.size()));
        tryOn.put("conversionNote","Purchase conversion is inferred from matching try-on user/product orders. Add-to-cart events and provider costs are not currently tracked.");tryOn.put("providerCost",null);

        var summary=new LinkedHashMap<String,Object>(); summary.put("revenue",round(revenue));summary.put("orders",current.size());
        summary.put("averageOrderValue",valid.isEmpty()?0:round(validRevenue/valid.size()));summary.put("revenueChange",previousTotal==0?null:round((revenue-previousTotal)/previousTotal*1000)/10.0);
        var period=new LinkedHashMap<String,Object>();period.put("from",range.from().toString());period.put("to",range.to().toString());period.put("granularity",granularity);period.put("vendorId",vendor);
        var result=new LinkedHashMap<String,Object>();result.put("period",period);result.put("summary",summary);
        result.put("revenue",Map.of("current",seriesRows(buckets,revenueByPeriod),"previous",seriesRows(buckets,previousRevenue)));
        result.put("ordersOverTime",seriesRows(buckets,ordersByPeriod));result.put("orderStatus",status);
        result.put("salesByCategory",top(categorySales));result.put("topProducts",topProducts);result.put("salesByColor",top(colorSales));
        result.put("customers",customerAnalytics);result.put("payment",payment);result.put("inventory",inventory);result.put("tryOn",tryOn);
        return result;
    }

    record JwtActor(String id,String role) {}
    private record Range(Instant from,Instant to) {}
    private Range range(String from,String to) {
        Instant end=to==null?LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1):bound(to,true);
        Instant start=from==null?LocalDate.ofInstant(end,ZoneOffset.UTC).minusDays(29).atStartOfDay(ZoneOffset.UTC).toInstant():bound(from,false);
        if(start.isAfter(end))throw ApiError.bad("Use a valid date range"); return new Range(start,end);
    }
    private Instant bound(String value,boolean end) {
        try { return end?LocalDate.parse(value).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1):LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant(); }
        catch(DateTimeParseException ignored) { try{return Instant.parse(value);}catch(Exception e){throw ApiError.bad("Use a valid date range");} }
    }
    private boolean in(Map<String,Object> row,Range r) { return in(row.get("createdAt"),r); }
    private boolean in(Object raw,Range r) { Instant t=instant(raw); return !t.isBefore(r.from())&&!t.isAfter(r.to()); }
    private List<String> buckets(Range r,String granularity) {
        var values=new LinkedHashSet<String>(); LocalDate date=LocalDate.ofInstant(r.from(),ZoneOffset.UTC),last=LocalDate.ofInstant(r.to(),ZoneOffset.UTC);
        while(!date.isAfter(last)){values.add(key(date.atStartOfDay(ZoneOffset.UTC).toInstant(),granularity));date=date.plusDays(1);} return new ArrayList<>(values);
    }
    private String key(Instant instant,String g) {
        LocalDate date=LocalDate.ofInstant(instant,ZoneOffset.UTC);
        if("monthly".equals(g))return String.format("%04d-%02d",date.getYear(),date.getMonthValue());
        if("weekly".equals(g))return date.with(java.time.DayOfWeek.MONDAY).toString();
        return date.toString();
    }
    private Map<String,Double> series(List<String> buckets,List<Map<String,Object>> rows,String g,java.util.function.ToDoubleFunction<Map<String,Object>> value,Range shift) {
        var out=new LinkedHashMap<String,Double>();buckets.forEach(b->out.put(b,0.0));
        Instant target=buckets.isEmpty()?Instant.EPOCH:bucketStart(buckets.getFirst(),g);
        long duration=shift==null?0:Duration.between(shift.from(),shift.to()).toMillis()+1;
        for(var row:rows){Instant time=instant(row.get("createdAt"));if(shift!=null)time=target.plusMillis(Duration.between(shift.from(),time).toMillis());
            String k=key(time,g);if(out.containsKey(k))out.merge(k,value.applyAsDouble(row),Double::sum);}
        out.replaceAll((k,v)->round(v));return out;
    }
    private Instant bucketStart(String b,String g) { if("monthly".equals(g))return YearMonth.parse(b).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();return LocalDate.parse(b).atStartOfDay(ZoneOffset.UTC).toInstant(); }
    private List<Map<String,Object>> seriesRows(List<String>b,Map<String,Double> values){return b.stream().map(k->pair(k,values.getOrDefault(k,0.0))).toList();}
    private Map<String,Object> pair(String label,Object value){var m=new LinkedHashMap<String,Object>();m.put("label",label);m.put("value",value);return m;}
    private List<Map<String,Object>> top(Map<String,Double> values){return values.entrySet().stream().map(e->pair(e.getKey(),round(e.getValue()))).sorted((a,b)->Double.compare(number(b.get("value")),number(a.get("value")))).limit(10).toList();}
    private List<Map<String,Object>> maps(Object raw){if(!(raw instanceof List<?> l))return List.of();return l.stream().filter(Map.class::isInstance).map(x->(Map<String,Object>)x).toList();}
    private String ref(Object raw){if(raw instanceof Map<?,?> m)return str(m.get("_id"));return str(raw);}
    private String str(Object raw){return raw==null?null:raw.toString();}
    private double number(Object raw){if(raw instanceof Number n)return n.doubleValue();try{return raw==null?0:Double.parseDouble(raw.toString());}catch(Exception e){return 0;}}
    private double round(double n){return BigDecimal.valueOf(n).setScale(2,RoundingMode.HALF_UP).doubleValue();}
    private Instant instant(Object raw){if(raw instanceof Instant i)return i;if(raw instanceof java.util.Date d)return d.toInstant();return Instant.parse(raw.toString());}
}

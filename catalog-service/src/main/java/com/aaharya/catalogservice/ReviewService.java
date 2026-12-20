package com.aaharya.catalogservice;

import com.aaharya.security.ApiError;
import java.math.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class ReviewService {
    private final JdbcTemplate db;
    private final OrdersClient orders;
    private final ObjectMapper json;
    private final String token;
    ReviewService(JdbcTemplate db,OrdersClient orders,ObjectMapper json,@Value("$" + "{app.service-token}") String token) {
        this.db=db; this.orders=orders; this.json=json; this.token=token;
    }
    record Input(Integer rating,String title,String comment,List<String> images) {}
    record Create(String product,String order,Integer rating,String title,String comment,List<String> images) {}
    static void id(String id) {
        if (id==null || !id.matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid ID");
    }
    static void validate(Integer rating,String title,String comment) {
        if (rating!=null && (rating<1 || rating>5)) throw ApiError.bad("Rating must be between 1 and 5");
        if (title!=null && title.length()>100 || comment!=null && comment.length()>1000) throw ApiError.bad("Review text is too long");
    }
    void lockProduct(String product) {
        if (db.queryForList("select id from catalog_entries where id=? and kind='product' for update",product).isEmpty())
            throw CatalogService.missing("product",product);
    }
    Map<String,Object> order(String order,String user) {
        id(order);
        Map<String,Object> result;
        try { result=orders.reviewContext(order,token); }
        catch (feign.FeignException.NotFound e) { throw new ApiError(404,"Not Found","Order not found"); }
        if (!user.equals(Objects.toString(result.get("customer"),""))) throw ApiError.forbidden("Access denied");
        return result;
    }
    @Transactional
    Map<String,Object> create(Create dto,String user) {
        id(dto.product()); id(dto.order()); id(user);
        validate(dto.rating(),dto.title(),dto.comment());
        if (dto.rating()==null) throw ApiError.bad("Rating is required");
        var order=order(dto.order(),user);
        boolean purchased="delivered".equals(order.get("status")) && order.get("items") instanceof List<?> items &&
            items.stream().anyMatch(i -> i instanceof Map<?,?> m && dto.product().equals(Objects.toString(m.get("product"),"")));
        if (!purchased) throw ApiError.forbidden("You can only review products from your delivered orders");
        lockProduct(dto.product());
        db.update("""
            insert into product_reviews(id,product_id,user_id,order_id,rating,title,comment,images)
            values (?,?,?,?,?,?,?,cast(? as jsonb))
            on conflict(product_id,user_id,order_id) do update set rating=excluded.rating,title=excluded.title,
              comment=excluded.comment,images=coalesce(cast(? as jsonb),product_reviews.images),updated_at=now()
            """,Ids.create(),dto.product(),user,dto.order(),dto.rating(),dto.title(),dto.comment(),
            json.writeValueAsString(dto.images()==null?List.of():dto.images()),
            dto.images()==null?null:json.writeValueAsString(dto.images()));
        refresh(dto.product());
        return view(db.queryForMap("select *, images::text as image_json from product_reviews where product_id=? and user_id=? and order_id=?",dto.product(),user,dto.order()));
    }
    void refresh(String product) {
        db.update("""
            update catalog_entries set rating=coalesce((select round(avg(rating),1) from product_reviews where product_id=?),0),
            review_count=(select count(*) from product_reviews where product_id=?),
            data=jsonb_set(jsonb_set(data,'{rating}',to_jsonb(coalesce((select round(avg(rating),1) from product_reviews where product_id=?),0))),
            '{reviewCount}',to_jsonb((select count(*) from product_reviews where product_id=?))),
            version=version+1,updated_at=now() where id=? and kind='product'
            """,product,product,product,product,product);
    }
    Map<String,Object> view(Map<String,Object> r) {
        var m=new LinkedHashMap<String,Object>();
        m.put("_id",r.get("id")); m.put("product",r.get("product_id")); m.put("user",r.get("user_id"));
        m.put("order",r.get("order_id")); m.put("rating",r.get("rating")); m.put("title",r.get("title"));
        m.put("comment",r.get("comment")); m.put("images",json.readValue(r.get("image_json").toString(),List.class));
        m.put("isVerifiedPurchase",true); m.put("helpfulCount",0);
        m.put("createdAt",r.get("created_at")); m.put("updatedAt",r.get("updated_at")); return m;
    }
    Map<String,Object> list(String product,int limit,int skip) {
        id(product);
        if (limit<0 || skip<0) throw ApiError.bad("Invalid pagination");
        var rows=db.queryForList("select *,images::text as image_json from product_reviews where product_id=? order by created_at desc limit ? offset ?",product,Math.min(limit,100),skip);
        return Map.of("reviews",rows.stream().map(this::view).toList(),"total",db.queryForObject("select count(*) from product_reviews where product_id=?",Long.class,product));
    }
    Map<String,Object> summary(String product) {
        id(product);
        var dist=new LinkedHashMap<String,Long>();
        for (int i=1;i<=5;i++) dist.put(""+i,0L);
        db.queryForList("select rating,count(*) as n from product_reviews where product_id=? group by rating",product)
            .forEach(r -> dist.put(r.get("rating").toString(),((Number)r.get("n")).longValue()));
        long count=dist.values().stream().mapToLong(Long::longValue).sum();
        long sum=dist.entrySet().stream().mapToLong(e -> Long.parseLong(e.getKey())*e.getValue()).sum();
        double average=count==0?0:BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(count),1,RoundingMode.HALF_UP).doubleValue();
        var m=new LinkedHashMap<String,Object>();
        m.put("averageRating",average); m.put("totalReviews",count); m.put("average",average); m.put("count",count); m.put("distribution",dist);
        for (int i=1;i<=5;i++) m.put(List.of("one","two","three","four","five").get(i-1)+"StarCount",dist.get(""+i));
        return m;
    }
    List<Map<String,Object>> byOrder(String orderId,String user) {
        var order=order(orderId,user);
        var rows=db.queryForList("select *,images::text as image_json from product_reviews where order_id=? and user_id=?",orderId,user);
        var indexed=new HashMap<String,Map<String,Object>>();
        rows.forEach(r -> indexed.put(r.get("product_id").toString(),r));
        var result=new ArrayList<Map<String,Object>>();
        if (order.get("items") instanceof List<?> items) for (var item:items) {
            if (!(item instanceof Map<?,?> line)) continue;
            String product=Objects.toString(line.get("product"),"");
            var r=indexed.get(product); var m=new LinkedHashMap<String,Object>();
            m.put("productId",product); m.put("hasReview",r!=null);
            if (r!=null) { m.put("reviewId",r.get("id")); m.put("rating",r.get("rating")); m.put("comment",r.get("comment"));
                m.put("images",json.readValue(r.get("image_json").toString(),List.class)); }
            result.add(m);
        }
        return result;
    }
    @Transactional
    Map<String,Object> change(String rid,String user,Input input,boolean delete) {
        id(rid); id(user);
        if (!delete) validate(input.rating(),input.title(),input.comment());
        var rows=db.queryForList("select product_id from product_reviews where id=? and user_id=?",rid,user);
        if (rows.isEmpty()) throw new ApiError(404,"Not Found","Review not found");
        String product=rows.getFirst().get("product_id").toString(); lockProduct(product);
        if (delete) db.update("delete from product_reviews where id=? and user_id=?",rid,user);
        else db.update("""
            update product_reviews set rating=coalesce(?,rating),title=coalesce(?,title),comment=coalesce(?,comment),
            images=coalesce(cast(? as jsonb),images),updated_at=now() where id=? and user_id=?
            """,input.rating(),input.title(),input.comment(),input.images()==null?null:json.writeValueAsString(input.images()),rid,user);
        refresh(product);
        if (delete) return Map.of("message","Review deleted successfully");
        return view(db.queryForMap("select *,images::text as image_json from product_reviews where id=?",rid));
    }
}

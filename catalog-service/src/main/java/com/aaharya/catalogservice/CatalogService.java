package com.aaharya.catalogservice;

import com.aaharya.security.ApiError;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogService {
    private final CatalogRepository repo;
    private final IdentityClient identity;
    private final NamedParameterJdbcTemplate sql;
    private final String token;
    CatalogService(CatalogRepository repo, IdentityClient identity, NamedParameterJdbcTemplate sql,
                   @Value("${app.service-token}") String token) {
        this.repo=repo; this.identity=identity; this.sql=sql; this.token=token;
    }
    private static final Set<String> TAXONOMY=Set.of("name","slug","description","image","logo","sortOrder","isActive","category");
    private static final Set<String> PRODUCT=Set.of("name","description","category","subCategory","brand","price",
        "salePrice","discount","images","sizes","colors","material","returnPolicyNote","stock","sku","isFeatured",
        "isNewArrival","isActive","seller","approvalStatus","colourVariants");
    static ApiError missing(String kind,String id) {
        String label=switch(kind) { case "subcategory" -> "SubCategory"; default -> Character.toUpperCase(kind.charAt(0))+kind.substring(1); };
        return new ApiError(404,"Not Found",label+" with ID "+id+" not found");
    }
    static String role(Jwt jwt) { return jwt == null ? "" : Objects.toString(jwt.getClaimAsString("role"),""); }
    void admin(Jwt jwt) {
        if (!Set.of("admin","superadmin").contains(role(jwt))) throw ApiError.forbidden("Access denied");
    }
    void permission(Jwt jwt,String permission) {
        if (Set.of("admin","superadmin").contains(role(jwt))) return;
        if (!"seller".equals(role(jwt)) || jwt.getSubject()==null) throw ApiError.forbidden("Access denied");
        Map<String,Object> auth=identity.authorization(jwt.getSubject(),token);
        if (!Boolean.TRUE.equals(auth.get("active")) || !"seller".equals(auth.get("role")))
            throw ApiError.forbidden("Vendor account is not active");
        if (!(auth.get("permissions") instanceof List<?> list) || !list.contains(permission))
            throw ApiError.forbidden("Your vendor account does not have this permission");
    }
    private static String slug(Object name) {
        return Objects.toString(name,"").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
    }
    private static void allowed(Map<String,Object> input,Set<String> keys) {
        for (String key:input.keySet()) if (!keys.contains(key)) throw ApiError.bad("property "+key+" should not exist");
    }
    private static BigDecimal number(Object value,String field,BigDecimal fallback) {
        if (value == null) return fallback;
        if (!(value instanceof Number)) throw ApiError.bad(field+" must be a number");
        BigDecimal n=new BigDecimal(value.toString());
        if (n.signum()<0) throw ApiError.bad(field+" must not be less than 0");
        return n;
    }
    private static boolean bool(Object value,boolean fallback) {
        if (value == null) return fallback;
        if (!(value instanceof Boolean b)) throw ApiError.bad("Expected a boolean");
        return b;
    }
    private static String string(Object v) { return v == null ? null : v.toString(); }
    private void project(CatalogEntry e) {
        Map<String,Object> d=e.data;
        e.name=string(d.get("name"));
        if (e.name == null || e.name.isBlank()) throw ApiError.bad("name is required");
        e.slug=string(d.get("slug"));
        e.categoryId=string(d.get("category")); e.subcategoryId=string(d.get("subCategory"));
        e.brandId=string(d.get("brand")); e.sellerId=string(d.get("seller"));
        e.price=number(d.get("price"),"price",null);
        e.stock=number(d.get("stock"),"stock",BigDecimal.ZERO).intValueExact();
        e.rating=number(d.get("rating"),"rating",BigDecimal.ZERO);
        e.reviewCount=number(d.get("reviewCount"),"reviewCount",BigDecimal.ZERO).intValueExact();
        e.discount=number(d.get("discount"),"discount",BigDecimal.ZERO);
        e.active=bool(d.get("isActive"),true); e.featured=bool(d.get("isFeatured"),false);
        e.newArrival=bool(d.get("isNewArrival"),false); e.approval=string(d.get("approvalStatus"));
    }
    private CatalogEntry entry(String kind,String id) {
        return repo.findByIdAndKind(id,kind).orElseThrow(() -> missing(kind,id));
    }
    private Map<String,Object> raw(CatalogEntry e) {
        var d=new LinkedHashMap<>(e.data);
        d.put("_id",e.id); d.put("createdAt",e.createdAt); d.put("updatedAt",e.updatedAt);
        return d;
    }
    private Map<String,Object> view(CatalogEntry e) {
        var d=raw(e);
        if (!"product".equals(e.kind)) return d;
        for (String[] ref:new String[][]{{"category","category"},{"subCategory","subcategory"},{"brand","brand"}}) {
            String id=string(d.get(ref[0]));
            if (id != null) repo.findByIdAndKind(id,ref[1]).ifPresent(r -> {
                var m=new LinkedHashMap<String,Object>(); m.put("_id",r.id); m.put("name",r.name);
                if ("brand".equals(ref[0])) m.put("logo",r.data.get("logo"));
                d.put(ref[0],m);
            });
        }
        if (e.sellerId != null) {
            try { d.put("seller",identity.seller(e.sellerId,token)); }
            catch (feign.FeignException.NotFound ex) { d.put("seller",null); }
        }
        return d;
    }
    @Transactional(readOnly=true)
    List<Map<String,Object>> taxonomy(String kind,boolean inactive,String category) {
        return repo.findByKind(kind).stream().filter(e -> inactive || e.active)
            .filter(e -> category == null || category.equals(e.categoryId))
            .sorted(Comparator.comparing(e -> "brand".equals(kind) ? e.name :
                String.format("%012d",((Number)e.data.getOrDefault("sortOrder",0)).longValue())))
            .map(this::raw).toList();
    }
    @Transactional(readOnly=true)
    Map<String,Object> analytics(String sellerId) {
        var products=repo.findByKind("product").stream().filter(p -> sellerId==null || sellerId.equals(p.sellerId))
            .map(p -> { var m=new LinkedHashMap<String,Object>(); m.put("id",p.id); m.put("name",p.name); m.put("category",p.categoryId); m.put("stock",p.stock); return m; }).toList();
        var categories=repo.findByKind("category").stream().map(c -> Map.<String,Object>of("id",c.id,"name",c.name)).toList();
        var result=new LinkedHashMap<String,Object>(); result.put("products",products); result.put("categories",categories); return result;
    }
    @Transactional(readOnly=true)
    Map<String,Object> taxonomyOne(String kind,String id) { return raw(entry(kind,id)); }
    @Transactional
    Map<String,Object> saveTaxonomy(String kind,String id,Map<String,Object> input,Jwt jwt) {
        admin(jwt); allowed(input,TAXONOMY);
        CatalogEntry e=id == null ? new CatalogEntry() : entry(kind,id);
        e.kind=kind;
        if (id == null) {
            e.data.put("isActive",true);
            if (!"brand".equals(kind)) e.data.put("sortOrder",0);
        }
        e.data.putAll(input);
        if (id == null && e.data.get("slug")==null) e.data.put("slug",slug(e.data.get("name")));
        if ("subcategory".equals(kind) && e.data.get("category")==null) throw ApiError.bad("category is required");
        project(e);
        try { repo.saveAndFlush(e); } catch (DataIntegrityViolationException ex) { throw ApiError.conflict("Duplicate category or brand"); }
        return raw(e);
    }
    @Transactional
    Map<String,Object> deleteTaxonomy(String kind,String id,Jwt jwt) {
        admin(jwt); CatalogEntry e=entry(kind,id);
        if ("category".equals(kind)) repo.deleteAll(repo.findByKind("subcategory").stream()
            .filter(s -> id.equals(s.categoryId)).toList());
        repo.delete(e);
        String label="subcategory".equals(kind) ? "SubCategory" : Character.toUpperCase(kind.charAt(0))+kind.substring(1);
        return Map.of("message",label+" deleted successfully");
    }
    private void manage(CatalogEntry e,Jwt jwt) {
        permission(jwt,"catalog:write");
        if ("seller".equals(role(jwt)) && !Objects.equals(e.sellerId,jwt.getSubject()))
            throw ApiError.forbidden("You can only manage your own products");
    }
    private void normalize(Map<String,Object> d) {
        if (!(d.get("colourVariants") instanceof List<?> variants)) return;
        var colors=new ArrayList<String>(); var sizes=new LinkedHashSet<String>();
        var flat=new ArrayList<Map<String,Object>>(); var rows=new ArrayList<Map<String,Object>>();
        int total=0; int index=0;
        for (Object obj:variants) {
            if (!(obj instanceof Map<?,?> v)) throw ApiError.bad("Invalid colourVariants");
            String color=Objects.toString(v.get("color"),"").trim();
            if (color.isEmpty()) throw ApiError.bad("color is required");
            var row=new LinkedHashMap<String,Object>();
            v.forEach((k,val) -> row.put(k.toString(),val));
            row.putIfAbsent("_id",Ids.create()); row.put("color",color);
            row.putIfAbsent("sortOrder",index++); row.putIfAbsent("isDefault",false);
            row.putIfAbsent("images",List.of()); row.putIfAbsent("sizeStocks",List.of());
            if (!(row.get("sizeStocks") instanceof List<?> stocks)) throw ApiError.bad("Invalid sizeStocks");
            var clean=new ArrayList<Map<String,Object>>();
            for (Object item:stocks) {
                if (!(item instanceof Map<?,?> st)) throw ApiError.bad("Invalid sizeStocks");
                var s=new LinkedHashMap<String,Object>(); st.forEach((k,val) -> s.put(k.toString(),val));
                String size=Objects.toString(s.get("size"),"").trim();
                if (size.isEmpty()) throw ApiError.bad("size is required");
                int stock=number(s.get("stock"),"stock",BigDecimal.ZERO).intValueExact();
                s.putIfAbsent("_id",Ids.create()); s.put("size",size); s.put("stock",stock); clean.add(s);
                sizes.add(size); total+=stock;
                var f=new LinkedHashMap<String,Object>(); f.put("color",color); f.put("size",size);
                for (String key:List.of("colorCode","images")) if (row.get(key)!=null) f.put(key,row.get(key));
                for (String key:List.of("sku","stock","price")) if (s.get(key)!=null) f.put(key,s.get(key));
                flat.add(f);
            }
            row.put("sizeStocks",clean); colors.add(color); rows.add(row);
        }
        rows.sort(Comparator.comparingInt(r -> ((Number)r.get("sortOrder")).intValue()));
        if (!rows.isEmpty() && rows.stream().noneMatch(r -> Boolean.TRUE.equals(r.get("isDefault")))) rows.getFirst().put("isDefault",true);
        d.put("colourVariants",rows); d.put("variants",flat); d.put("colors",colors); d.put("sizes",new ArrayList<>(sizes));
        if (!flat.isEmpty()) d.put("stock",total);
        rows.stream().filter(r -> Boolean.TRUE.equals(r.get("isDefault"))).findFirst().ifPresent(r -> {
            if (r.get("images") instanceof List<?> imgs && !imgs.isEmpty()) d.put("images",imgs);
        });
    }
    @Transactional
    Map<String,Object> saveProduct(String id,Map<String,Object> input,Jwt jwt) {
        permission(jwt,"catalog:write"); allowed(input,PRODUCT);
        CatalogEntry e=id == null ? new CatalogEntry() : entry("product",id);
        if (id != null) manage(e,jwt);
        if (input.containsKey("returnPolicyNote")) admin(jwt);
        e.kind="product";
        if (id == null) {
            for (String k:List.of("images","sizes","colors","colourVariants","variants")) e.data.put(k,List.of());
            for (String k:List.of("discount","stock","rating","reviewCount")) e.data.put(k,0);
            e.data.put("isActive",true); e.data.put("isFeatured",false); e.data.put("isNewArrival",false);
        }
        e.data.putAll(input);
        if (id == null) e.data.put("slug",slug(e.data.get("name")));
        if ("seller".equals(role(jwt))) {
            if (id == null) e.data.put("seller",jwt.getSubject());
            String requested=string(input.get("approvalStatus"));
            if (id == null && !"pending".equals(requested)) e.data.put("approvalStatus","draft");
            else if (!"draft".equals(requested)) {
                e.data.put("approvalStatus","pending"); e.data.put("approvalRequestedAt",Instant.now().toString());
            }
        } else e.data.putIfAbsent("approvalStatus","approved");
        if (input.containsKey("colourVariants")) normalize(e.data);
        if (e.data.get("category")==null || e.data.get("price")==null) throw ApiError.bad("category and price are required");
        project(e);
        if (id == null) {
            String base=e.slug;
            for (int i=2;repo.findByKindAndSlug("product",e.slug).isPresent() && i<=11;i++) {
                e.slug=base+"-"+i; e.data.put("slug",e.slug);
            }
        }
        try { repo.saveAndFlush(e); } catch (DataIntegrityViolationException ex) { throw ApiError.conflict("A product with this name already exists."); }
        return view(e);
    }
    @Transactional
    Map<String,Object> action(String id,String action,Object value,Jwt jwt) {
        CatalogEntry e=entry("product",id);
        if ("approve".equals(action) || "reject".equals(action)) {
            admin(jwt);
            e.data.put("approvalStatus","approve".equals(action) ? "approved" : "rejected");
            if ("approve".equals(action)) {
                e.data.put("isActive",true); e.data.put("approvedBy",jwt.getSubject());
                e.data.put("approvedAt",Instant.now().toString()); e.data.remove("rejectionReason");
            } else e.data.put("rejectionReason",value);
        } else {
            manage(e,jwt);
            switch(action) {
                case "submit" -> { e.data.put("approvalStatus","pending"); e.data.put("approvalRequestedAt",Instant.now().toString()); e.data.remove("rejectionReason"); }
                case "featured" -> e.data.put("isFeatured",bool(value,false));
                case "new-arrival" -> e.data.put("isNewArrival",bool(value,false));
                case "active" -> e.data.put("isActive",bool(value,false));
                default -> throw ApiError.bad("Invalid action");
            }
        }
        project(e); return view(repo.saveAndFlush(e));
    }
    @Transactional
    Map<String,Object> deleteProduct(String id,Jwt jwt) {
        CatalogEntry e=entry("product",id); manage(e,jwt); repo.delete(e);
        return Map.of("message","Product deleted successfully");
    }
    @Transactional(readOnly=true)
    Map<String,Object> product(String id,boolean bySlug,Jwt jwt) {
        CatalogEntry e=bySlug ? repo.findByKindAndSlug("product",id).orElseThrow(() -> missing("product",id)) : entry("product",id);
        if (jwt==null || "customer".equals(role(jwt))) {
            if (!e.active || (e.approval!=null && !"approved".equals(e.approval))) throw missing("product",id);
        } else if ("seller".equals(role(jwt)) && !Objects.equals(e.sellerId,jwt.getSubject())) throw missing("product",id);
        return view(e);
    }
    private String resolve(String kind,String value) {
        if (value.matches("[a-fA-F0-9]{24}")) return value;
        return repo.findByKind(kind).stream().filter(e -> e.active &&
            (value.equalsIgnoreCase(e.name) || value.equalsIgnoreCase(e.slug))).map(e -> e.id).findFirst().orElse("");
    }
    @Transactional(readOnly=true)
    List<Map<String,Object>> products(Map<String,String> f,Jwt jwt) {
        var query=new StringBuilder("select id from catalog_entries where kind='product'");
        var args=new HashMap<String,Object>();
        boolean publicUser=jwt==null || "customer".equals(role(jwt));
        if (publicUser) query.append(" and active=true and (approval='approved' or approval is null)");
        else if (f.containsKey("approvalStatus")) { query.append(" and approval=:approval"); args.put("approval",f.get("approvalStatus")); }
        if (!publicUser && "seller".equals(role(jwt))) { query.append(" and seller_id=:seller"); args.put("seller",jwt.getSubject()); }
        else if (f.containsKey("seller")) { query.append(" and seller_id=:seller"); args.put("seller",f.get("seller")); }
        for (String key:List.of("category","subCategory","brand")) if (f.containsKey(key)) {
            String kind=key.equals("subCategory") ? "subcategory" : key;
            String resolved=resolve(kind,f.get(key));
            if (key.equals("category") && resolved.isEmpty()) {
                query.append(" and subcategory_id=:category"); args.put("category",resolve("subcategory",f.get(key)));
            } else {
                String col=key.equals("subCategory") ? "subcategory_id" : key+"_id";
                query.append(" and ").append(col).append("=:").append(key); args.put(key,resolved);
            }
        }
        if (f.containsKey("search") && !f.get("search").isBlank()) {
            query.append(" and (lower(name) like :search escape '!' or lower(coalesce(data->>'description','')) like :search escape '!' or lower(coalesce(data->>'sku','')) like :search escape '!')");
            args.put("search","%"+f.get("search").toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%");
        }
        for (String key:List.of("minPrice","maxPrice","minRating","discount")) if (f.containsKey(key)) {
            String col=switch(key) { case "minRating" -> "rating"; case "discount" -> "discount"; default -> "price"; };
            query.append(" and ").append(col).append(key.equals("maxPrice") ? "<=:" : ">=:").append(key);
            try { args.put(key,new BigDecimal(f.get(key))); } catch (NumberFormatException ex) { throw ApiError.bad("Invalid "+key); }
        }
        for (String key:List.of("isFeatured","isNewArrival")) if (f.containsKey(key)) {
            query.append(" and ").append(key.equals("isFeatured") ? "featured" : "new_arrival").append("=:").append(key);
            args.put(key,"true".equals(f.get(key)));
        }
        if (f.containsKey("material")) { query.append(" and lower(data->>'material') like :material escape '!'"); args.put("material","%"+f.get("material").toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%"); }
        for (String key:List.of("sizes","colors")) if (f.containsKey(key) && !f.get(key).isBlank()) {
            query.append(" and exists (select 1 from jsonb_array_elements_text(coalesce(data->'").append(key).append("','[]'::jsonb)) x where lower(x) in (:").append(key).append("))");
            args.put(key,Arrays.stream(f.get(key).split(",")).map(s -> s.trim().toLowerCase(Locale.ROOT)).toList());
        }
        query.append(" order by ").append(switch(f.getOrDefault("sortBy","")) {
            case "price-asc" -> "price asc"; case "price-desc" -> "price desc";
            case "rating" -> "rating desc, review_count desc"; case "popularity" -> "review_count desc, rating desc";
            case "discount" -> "discount desc"; case "name" -> "name asc"; default -> "created_at desc";
        }).append(", id");
        List<String> ids=sql.queryForList(query.toString(),args,String.class);
        var byId=new HashMap<String,CatalogEntry>();
        repo.findAllById(ids).forEach(e -> byId.put(e.id,e));
        return ids.stream().map(byId::get).filter(Objects::nonNull).map(this::view).toList();
    }
    @Transactional(readOnly=true)
    Map<String,Object> filters() {
        var result=new LinkedHashMap<String,Object>();
        for (String key:List.of("materials","sizes","colors")) {
            var set=new TreeSet<String>();
            for (CatalogEntry e:repo.findByKind("product")) {
                Object v=e.data.get(key.equals("materials") ? "material" : key);
                if (v instanceof List<?> l) l.forEach(x -> { if (x != null && !x.toString().isBlank()) set.add(x.toString()); });
                else if (v instanceof String s && !s.isBlank()) set.add(s);
            }
            result.put(key,set);
        }
        return result;
    }
}

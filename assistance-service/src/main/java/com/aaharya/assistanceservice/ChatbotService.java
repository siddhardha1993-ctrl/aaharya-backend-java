package com.aaharya.assistanceservice;

import com.aaharya.security.ApiError;
import java.math.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
class ChatbotService {
 private static final Set<String> INTENTS=Set.of("product_search","recommendation","product_question","compare",
  "cart_query","cart_action","order_history","order_status","checkout","coupon_query","faq_query","cancel_order",
  "return_order","wishlist_query","wishlist_action","support_request","general");
 private static final Set<String> AUDIO=Set.of("audio/webm","audio/mp4","audio/ogg","audio/wav","audio/mpeg");
 private final AiClient ai; private final CatalogClient catalog; private final OrdersClient orders; private final ShoppingClient shopping;
 ChatbotService(AiClient ai,CatalogClient catalog,OrdersClient orders,ShoppingClient shopping) {
  this.ai=ai; this.catalog=catalog; this.orders=orders; this.shopping=shopping;
 }
 record History(String role,String content) {}
 record CartLine(String productId,int quantity,String size,String color) {}
 record MessageRequest(String message,List<History> history,List<CartLine> cart,Map<String,Object> searchFilters,String currentProductId) {}
 record CartAction(String operation,String productId,Integer quantity,String size,String color,List<CartLine> cart) {}
 private static Map<String,Object> map(Object value) {
  if (!(value instanceof Map<?,?> m)) return Map.of();
  var out=new LinkedHashMap<String,Object>(); m.forEach((k,v)->out.put(k.toString(),v)); return out;
 }
 private static String str(Object x) { return x==null?null:x.toString(); }
 private static double num(Object x) {
  if (x instanceof Number n) return n.doubleValue();
  try { return x==null?0:Double.parseDouble(x.toString()); } catch(Exception e) { return 0; }
 }
 private static List<String> strings(Object x) {
  if (!(x instanceof List<?> l)) return List.of();
  return l.stream().filter(Objects::nonNull).map(Object::toString).filter(s -> !s.isBlank()).limit(20).toList();
 }
 private static boolean same(String a,String b) { return a!=null && b!=null && a.trim().equalsIgnoreCase(b.trim()); }
 private static void validId(String id) {
  if (id==null || !id.matches("[a-fA-F0-9]{24}")) throw ApiError.bad("Invalid product ID.");
 }
 private static Map<String,Object> card(Map<String,Object> p) {
  var out=new LinkedHashMap<String,Object>();
  for (String key:List.of("_id","slug","name","description","price","salePrice","discount","stock","rating","material","category","brand","colourVariants","variants"))
   if (p.containsKey(key)) out.put(key,p.get(key));
  for (String key:List.of("images","sizes","colors")) out.put(key,strings(p.get(key)));
  if (!out.containsKey("name")) out.put("name","Product");
  return out;
 }
 private List<Map<String,Object>> verifyCart(List<CartLine> lines) {
  if (lines==null) return List.of();
  if (lines.size()>30) throw ApiError.bad("Cart has too many items.");
  var out=new ArrayList<Map<String,Object>>();
  for (var line:lines) {
   if (line==null || line.quantity()<1 || line.quantity()>50) throw ApiError.bad("Invalid cart quantity.");
   validId(line.productId());
   try {
    var p=card(catalog.product(line.productId()));
    var v=new LinkedHashMap<String,Object>(); v.put("productId",line.productId()); v.put("product",p);
    v.put("quantity",line.quantity()); v.put("size",line.size()); v.put("color",line.color());
    v.put("unitPrice",num(p.get("salePrice"))>0?num(p.get("salePrice")):num(p.get("price"))); out.add(v);
   } catch (feign.FeignException.NotFound ignored) { }
  }
  return out;
 }
 private Map<String,Object> interpret(MessageRequest req,List<Map<String,Object>> cart) {
  var payload=new LinkedHashMap<String,Object>(); payload.put("message",req.message());
  payload.put("history",req.history()==null?List.of():req.history().stream().filter(Objects::nonNull).skip(Math.max(0,req.history().size()-8)).toList());
  payload.put("active_filters",req.searchFilters()==null?Map.of():req.searchFilters());
  payload.put("cart",cart.stream().map(x -> {
   var p=map(x.get("product")); return fields("name",p.get("name"),"quantity",x.get("quantity"),"size",x.get("size"),"color",x.get("color"));
  }).toList());
  var result=ai.call("/interpret",payload);
  if (!INTENTS.contains(str(result.get("intent")))) throw new ApiError(502,"Bad Gateway","The chat assistant returned an invalid intent.");
  return result;
 }
 private static Map<String,Object> fields(Object... kv) {
  var out=new LinkedHashMap<String,Object>();
  for (int i=0;i+1<kv.length;i+=2) if (kv[i+1]!=null) out.put(kv[i].toString(),kv[i+1]);
  return out;
 }
 private Map<String,String> productFilters(Map<String,Object> raw,String fallback) {
  var f=new LinkedHashMap<String,String>();
  String search=str(raw.get("search")); if (search==null || search.isBlank()) search=fallback;
  if (search!=null && !search.isBlank()) f.put("search",search);
  for (String k:List.of("category","brand","material")) if (str(raw.get(k))!=null && !str(raw.get(k)).isBlank()) f.put(k,str(raw.get(k)));
  if (raw.get("min_price") instanceof Number n) f.put("minPrice",n.toString());
  if (raw.get("max_price") instanceof Number n) f.put("maxPrice",n.toString());
  for (String k:List.of("sizes","colors")) {
   var values=strings(raw.get(k)); if (!values.isEmpty()) f.put(k,String.join(",",values));
  }
  f.put("sortBy","rating");
  return f;
 }
 private List<Map<String,Object>> find(Map<String,Object> filters,String fallback) {
  var rows=catalog.search(productFilters(filters,fallback));
  return rows.stream()
   .filter(p -> !Boolean.TRUE.equals(filters.get("in_stock")) || num(p.get("stock")) > 0)
   .limit(6).map(ChatbotService::card).toList();
 }
 private Map<String,Object> respond(String message,List<History> history,Map<String,Object> context) {
  var h=history==null?List.<History>of():history.stream().filter(Objects::nonNull).skip(Math.max(0,history.size()-8)).toList();
  var result=ai.call("/respond",fields("message",message,"history",h,"context",context));
  String answer=str(result.get("answer"));
  if (answer==null || answer.isBlank()) throw new ApiError(502,"Bad Gateway","The chat assistant returned an invalid answer.");
  return result;
 }
 Map<String,Object> message(MessageRequest req,org.springframework.security.oauth2.jwt.Jwt jwt) {
  if (req==null || req.message()==null || req.message().isBlank() || req.message().length()>1000) throw ApiError.bad("Invalid chat message.");
  if (req.history()!=null && (req.history().size()>8 || req.history().stream().anyMatch(h -> h==null || !Set.of("user","assistant").contains(h.role()) || h.content()==null || h.content().length()>2000)))
   throw ApiError.bad("Invalid chat history.");
  if (req.message().matches("(?is).*\\b(notifications?|alerts?)\\b.*"))
   return fields("intent","general","answer","I cannot access account notifications from chat. Please check the Notifications section of your account.","products",List.of());
  var cart=verifyCart(req.cart());
  var intent=interpret(req,cart); String name=str(intent.get("intent"));
  var filters=map(intent.get("filters"));
  String query=str(intent.get("product_query"));
  String bearer=jwt==null?null:"Bearer "+jwt.getTokenValue();
  if (Set.of("cancel_order","return_order","order_history","order_status").contains(name)) {
   if (bearer==null) return fields("intent",name,"answer","Please sign in to view or change your orders.","requiresAuthentication",true);
   if (Set.of("order_history","order_status").contains(name)) {
    List<Map<String,Object>> rows;
    try {
     String orderId=str(intent.get("order_id"));
     rows=orderId!=null && "order_status".equals(name)?List.of(orders.customerOrder(orderId,bearer)):orders.customerOrders(jwt.getSubject(),bearer).stream().limit(10).toList();
    } catch(feign.FeignException.NotFound e) { rows=List.of(); }
    return fields("intent",name,"answer",rows.isEmpty()?"I could not find orders in your account.":respond(req.message(),req.history(),fields("intent",name,"orders",rows)).get("answer"));
   }
   String orderId=str(intent.get("order_id"));
   if (orderId==null) return fields("intent",name,"answer","Please provide the order number from My Orders so I can check the right order.");
   Map<String,Object> order;
   try { order=orders.customerOrder(orderId,bearer); } catch(feign.FeignException.NotFound e) { return fields("intent",name,"answer","I could not find that order in your account."); }
   String status=Objects.toString(order.get("status"),"");
   if ("cancel_order".equals(name)) {
    if (Set.of("delivered","shipped","out_for_delivery").contains(status))
     return fields("intent",name,"answer","This order has already shipped or been delivered. Please request a return after delivery.");
    return fields("intent",name,"answer","Review the cancellation and confirm below. The order will not change before you confirm.",
      "actionProposal",fields("kind","cancel_order","orderId",orderId));
   }
   if (!"delivered".equals(status)) return fields("intent",name,"answer","The order must be delivered before a return can be requested.");
   if (str(intent.get("return_reason"))==null) return fields("intent",name,"answer","Please tell me why you would like to return the order.");
   return fields("intent",name,"answer","Review the return reason and confirm below. The backend will check order and item eligibility when submitted.",
      "actionProposal",fields("kind","return_order","orderId",orderId,"reason",intent.get("return_reason")));
  }
  if ("checkout".equals(name)) return bearer==null?fields("intent",name,"answer","Please sign in to continue to checkout.","requiresAuthentication",true):
   fields("intent",name,"answer","You can continue to checkout from your cart.","action",fields("type","navigate","url","/cart"));
  if ("support_request".equals(name)) return fields("intent",name,
   "answer","Review and edit the message below, add a reply-to email, then confirm to send it.",
   "supportRequest",fields("subject","Shopping assistant support request","message",req.message()));
  if ("faq_query".equals(name)) return fields("intent",name,"answer",faq(str(intent.get("faq_topic"))),"products",List.of());
  if ("coupon_query".equals(name)) return coupon(name,intent,cart);
  if (name.startsWith("wishlist_")) return wishlist(name,intent,bearer,req);
  if ("general".equals(name)) return fields("intent",name,
   "answer","I can help you find and compare products, answer product questions, assist with your cart, and check your orders. What would you like help with.",
   "products",List.of(),"searchFilters",filters);
  if ("cart_query".equals(name)) {
   double total=cart.stream().mapToDouble(x -> num(x.get("unitPrice"))*num(x.get("quantity"))).sum();
   var answer=respond(req.message(),req.history(),fields("intent",name,"cart",cart,"total",Math.round(total*100d)/100d));
   return fields("intent",name,"answer",answer.get("answer"),"products",cart.stream().map(x -> x.get("product")).toList());
  }
  if ("cart_action".equals(name)) return cartAction(req,intent,cart);
  if ("product_question".equals(name) && req.currentProductId()!=null) {
   validId(req.currentProductId()); var product=card(catalog.product(req.currentProductId()));
   var answer=respond(req.message(),req.history(),fields("intent",name,"products",List.of(product)));
   return fields("intent",name,"answer",answer.get("answer"),"products",List.of(product),"searchFilters",filters);
  }
  List<Map<String,Object>> products;
  if ("compare".equals(name) && intent.get("product_queries") instanceof List<?> queries) {
   var all=new LinkedHashMap<String,Map<String,Object>>();
   for (Object q:queries.stream().limit(3).toList()) for (var p:find(filters,str(q))) all.putIfAbsent(Objects.toString(p.get("_id"),""),p);
   products=all.values().stream().limit(6).toList();
  } else products=find(filters,query);
  if ("product_search".equals(name)) {
   return fields("intent",name,"answer",products.isEmpty()?"I could not find a product matching those details. Try adjusting the product type or budget.":"There are matching products in the catalog. Showing up to "+products.size()+" options below.",
    "products",products,"totalCount",products.size(),"searchFilters",filters);
  }
  if ("product_question".equals(name) && products.isEmpty()) return fields("intent",name,"answer","I could not find a matching product in the catalog. Check the product name or try a broader search.","products",List.of(),"searchFilters",filters);
  var facts=products.stream().map(p -> fields("id",p.get("_id"),"name",p.get("name"),"category",p.get("category"),
   "brand",p.get("brand"),"price",num(p.get("salePrice"))>0?p.get("salePrice"):p.get("price"),
   "description",p.get("description"),"material",p.get("material"),"sizes",p.get("sizes"),"colors",p.get("colors"),
   "stock",p.get("stock"),"rating",p.get("rating"))).toList();
  var answer=respond(req.message(),req.history(),fields("intent",name,"products",facts));
  return fields("intent",name,"answer",answer.get("answer"),"products",products,"searchFilters",filters);
 }
 private String faq(String topic) {
  return switch(Objects.toString(topic,"")) {
   case "cancellations" -> "Orders can be cancelled before they ship. Shipped or out-for-delivery orders cannot be cancelled; after delivery, request a return instead.";
   case "returns" -> "Return requests are available after delivery and must pass order and item eligibility checks. Check the return policy shown with your order.";
   case "shipping","delivery" -> "Delivery charges and estimates are shown at checkout. After dispatch, check tracking in My Orders.";
   case "payments" -> "Available payment methods are shown at checkout.";
   default -> "Which policy would you like to know about: shipping, delivery, payments, returns, or cancellations?";
  };
 }
 private Map<String,Object> coupon(String intent,Map<String,Object> parsed,List<Map<String,Object>> cart) {
  BigDecimal total=cart.stream().map(x->BigDecimal.valueOf(num(x.get("unitPrice"))).multiply(BigDecimal.valueOf(num(x.get("quantity")))))
    .reduce(BigDecimal.ZERO,BigDecimal::add).setScale(2,RoundingMode.HALF_UP);
  String code=str(parsed.get("coupon_code"));
  if (code!=null) try {
   var result=shopping.validateCoupon(fields("code",code,"orderTotal",total));
   return fields("intent",intent,"answer","That coupon is valid for this cart.","coupon",result);
  } catch(feign.FeignException e) { return fields("intent",intent,"answer","That coupon could not be applied to this cart.","coupon",fields("valid",false,"code",code)); }
  var offers=shopping.coupons();
  return fields("intent",intent,"answer",offers.isEmpty()?"There are no active coupons right now.":"These are the active coupons. Add products so I can check eligibility.",
    "couponOffers",offers);
 }
 private Map<String,Object> wishlist(String intent,Map<String,Object> parsed,String bearer,MessageRequest req) {
  if (bearer==null) return fields("intent",intent,"answer","Please sign in to view or change your wishlist.","requiresAuthentication",true);
  var raw=shopping.wishlist(bearer); var items=raw.get("items") instanceof List<?> l?l:List.of();
  var products=items.stream().map(ChatbotService::map).map(x->map(x.get("product"))).filter(x->x.get("_id")!=null).map(ChatbotService::card).toList();
  if ("wishlist_query".equals(intent)) return fields("intent",intent,"answer",products.isEmpty()?"Your wishlist is empty.":"You have "+products.size()+" product(s) in your wishlist.","products",products);
  String op=str(parsed.get("wishlist_operation"));
  String query=str(parsed.get("product_query"));
  if (query==null) return fields("intent",intent,"answer","Tell me which product to add to or remove from your wishlist.");
  if ("remove".equals(op)) {
   String[] terms=query.toLowerCase(Locale.ROOT).split("\\s+");
   var matches=products.stream().filter(p->{String n=Objects.toString(p.get("name"),"").toLowerCase(Locale.ROOT); return Arrays.stream(terms).allMatch(n::contains);}).toList();
   return fields("intent",intent,"answer",matches.isEmpty()?"I could not find that product in your wishlist.":"Choose the wishlist product you want to remove.","products",matches,"wishlistOperation",op);
  }
  var found=find(Map.of(),query);
  return fields("intent",intent,"answer",found.isEmpty()?"I could not find that product in the catalog.":"Choose the catalog product you want to add to your wishlist.","products",found,"wishlistOperation",op);
 }
 private Map<String,Object> cartAction(MessageRequest req,Map<String,Object> intent,List<Map<String,Object>> cart) {
  var action=map(intent.get("cart_action")); String op=str(action.get("operation"));
  String query=Objects.toString(action.get("product_query"),Objects.toString(intent.get("product_query"),""));
  if ("add".equals(op)) {
   var filters=map(intent.get("filters")); filters.put("search",query);
   String color=str(action.get("color")); if (color!=null) filters.put("colors",List.of(color));
   var products=find(filters,query);
   if (products.isEmpty()) return fields("intent","cart_action","answer","I could not find a matching product to add.","products",List.of());
   var proposal=products.size()==1?fields("operation","add","productId",products.getFirst().get("_id"),
    "quantity",Objects.requireNonNullElse(action.get("quantity"),1),"size",action.get("size"),"color",color):null;
   return fields("intent","cart_action","answer",proposal==null?"I found a few matching products. Choose one to add it to your cart.":"Review the product and confirm before I add it to your cart.",
    "products",products,"actionProposal",proposal);
  }
  if (query.isBlank()) return fields("intent","cart_action","answer","Tell me which product in your cart you want to change.");
  String[] terms=query.toLowerCase(Locale.ROOT).split("\\s+");
  var matches=cart.stream().filter(line->{var p=map(line.get("product")); String title=Objects.toString(p.get("name"),"")+" "+Objects.toString(line.get("size"),"")+" "+Objects.toString(line.get("color"),""); title=title.toLowerCase(Locale.ROOT); return Arrays.stream(terms).allMatch(title::contains);}).toList();
  if (matches.size()!=1) return fields("intent","cart_action","answer",matches.isEmpty()?"I could not find that product in your cart.":"More than one cart item matches. Please specify the product more precisely.",
    "products",matches.stream().map(x->x.get("product")).toList());
  var line=matches.getFirst();
  if ("set_quantity".equals(op) && !(action.get("quantity") instanceof Number)) return fields("intent","cart_action","answer","What quantity would you like for that product?");
  return fields("intent","cart_action","answer","Review and confirm this cart change.","products",List.of(line.get("product")),
    "actionProposal",fields("operation",op,"productId",line.get("productId"),"quantity",action.get("quantity"),"size",line.get("size"),"color",line.get("color")));
 }
 Map<String,Object> validateCartAction(CartAction action) {
  if (action==null || !Set.of("add","set_quantity","remove").contains(action.operation())) throw ApiError.bad("Invalid cart action.");
  validId(action.productId());
  var p=card(catalog.product(action.productId()));
  var sizes=strings(p.get("sizes")); var colors=strings(p.get("colors"));
  String size=action.size()!=null?action.size():sizes.size()==1?sizes.getFirst():null;
  String color=action.color()!=null?action.color():colors.size()==1?colors.getFirst():null;
  if ((sizes.size()>1&&size==null)||(colors.size()>1&&color==null))
   return fields("valid",false,"needsSelection",true,"product",p,"sizeOptions",sizes,"colorOptions",colors);
  if (size!=null && !sizes.isEmpty() && sizes.stream().noneMatch(x->same(x,size))) throw ApiError.bad("Select a valid product size.");
  if (color!=null && !colors.isEmpty() && colors.stream().noneMatch(x->same(x,color))) throw ApiError.bad("Select a valid product colour.");
  var cart=verifyCart(action.cart());
  var lines=cart.stream().filter(x->action.productId().equals(x.get("productId"))&&sameOrNull(str(x.get("size")),size)&&sameOrNull(str(x.get("color")),color)).toList();
  if (!"add".equals(action.operation())&&lines.isEmpty()) throw new ApiError(404,"Not Found","That product is not in your cart.");
  if (!"remove".equals(action.operation())) {
   if (action.quantity()==null||action.quantity()<1||action.quantity()>50) throw ApiError.bad("Enter a valid product quantity.");
   int stock=stock(p,size,color); int existing=lines.stream().mapToInt(x->(int)num(x.get("quantity"))).sum();
   int needed="add".equals(action.operation())?existing+action.quantity():action.quantity();
   if (stock<needed) throw ApiError.bad("Only "+stock+" item(s) are currently available for this selection.");
  }
  return fields("valid",true,"operation",action.operation(),"product",p,"quantity",action.quantity(),"size",size,"color",color);
 }
 private static boolean sameOrNull(String a,String b) { return a==null&&b==null || same(a,b); }
 private static int stock(Map<String,Object> p,String size,String color) {
  Object variants=p.get("colourVariants");
  if (variants instanceof List<?> list && color!=null) for (Object x:list) {
   var v=map(x); if (!same(color,str(v.get("color")))) continue;
   Object stocks=v.get("sizeStocks");
   if (stocks instanceof List<?> ss && size!=null) for (Object y:ss) { var row=map(y); if (same(size,str(row.get("size")))) return (int)num(row.get("stock")); }
   return (int)num(v.get("stock"));
  }
  return (int)num(p.get("stock"));
 }
 private static String sameOrNull(String a,String b,boolean notUsed) { return a; }
 Map<String,Object> transcribe(MultipartFile audio,String language) throws java.io.IOException {
  if (audio==null||audio.isEmpty()) throw ApiError.bad("No audio was recorded.");
  if (audio.getSize()>5L*1024*1024) throw ApiError.bad("The audio recording is too large.");
  String mime=Objects.toString(audio.getContentType(),"").split(";",2)[0].toLowerCase(Locale.ROOT);
  if (!AUDIO.contains(mime)) throw ApiError.bad("Unsupported audio format.");
  if (language==null || !Set.of("en","te").contains(language)) throw ApiError.bad("Unsupported audio language.");
  String encoded=Base64.getEncoder().encodeToString(audio.getBytes());
  var result=ai.call("/transcribe",fields("audio_base64",encoded,"mime_type",mime,"language",language));
  String transcript=str(result.get("transcript"));
  if (transcript==null||transcript.isBlank()) throw new ApiError(502,"Bad Gateway","The speech transcription service returned no transcript.");
  return Map.of("transcript",transcript.trim().substring(0,Math.min(1000,transcript.trim().length())));
 }
}
